package io.github.smsbridge.access

import io.github.smsbridge.data.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class OutgoingSmsControllerTest {
    private var now = 2_000_000_000_000L
    private val admin = FeishuUserGrant("ou_admin0001", role = FeishuRole.ADMIN)
    private var config = RelaySettings(bridgeEnabled = true, bridgeAppId = "cli_example00001", bridgeTenant = "tenant", remoteSmsEnabled = true, users = listOf(admin), redactCodes = false)
    private val rows = mutableMapOf<String, OutgoingSms>()
    private val store = object : SmsOutboxStore {
        override suspend fun byCommand(id: String) = rows.values.singleOrNull { it.commandId == id }
        override suspend fun get(token: String) = rows[token]
        override suspend fun insert(value: OutgoingSms) { if (byCommand(value.commandId) == null) rows[value.token] = value }
        override suspend fun claim(token: String, now: Long): Boolean {
            val row = rows[token] ?: return false
            if (row.state != "awaiting" || row.expiresAt < now) return false
            rows[token] = row.copy(state = "submitting", body = "")
            return true
        }
        override suspend fun submitted(token: String, state: String, result: String) { rows[token] = rows.getValue(token).copy(state = state, result = result) }
        override suspend fun cancel(token: String): Boolean {
            val row = rows.getValue(token)
            if (row.state != "awaiting") return false
            rows[token] = row.copy(state = "cancelled", body = ""); return true
        }
    }
    private var sent = 0
    private var lastSentBody = ""
    private var sub = 1
    private var throwAfterSubmission = false
    private var revokeDuringPreparation = false
    private val phone = object : PhoneSms {
        override fun prepare(recipient: String, body: String): SmsPreparation {
            if (revokeDuringPreparation) config = config.copy(users = emptyList())
            return SmsPreparation(sub, 1)
        }
        override fun send(value: OutgoingSms, stillAllowed: () -> Boolean) {
            check(stillAllowed())
            assertEquals("", rows.getValue(value.token).body)
            lastSentBody = value.body
            sent++
            if (throwAfterSubmission) error("modem timeout")
        }
    }
    private val code = "0123456789abcdef"
    private val controller = OutgoingSmsController({ config }, store, phone, { now }, { code })
    private suspend fun execute(kind: String, argument: String = code, id: String = kind, actor: String = admin.openId) =
        controller.execute(RemoteCommand(id, actor, kind, argument, now))
    private suspend fun draft() = execute("send", "+8613800000000 测试短信123456")

    @Test fun previewDoesNotSendAndRequiresSameAdminConfirmation() = runTest {
        val preview = draft()
        assertTrue(preview.contains("/confirm $code")); assertTrue(preview.contains("运营商费用")); assertEquals(0, sent)
        val other = admin.copy(openId = "ou_admin0002")
        config = config.copy(users = listOf(admin, other))
        assertTrue(execute("confirm", actor = other.openId).contains("无权访问")); assertEquals(0, sent)
        assertTrue(execute("confirm").contains("已提交")); assertEquals(1, sent)
    }
    @Test fun duplicateRequestsAndDifferentConfirmMessagesNeverRepeatModemSubmission() = runTest {
        draft(); draft(); assertEquals(1, rows.size)
        execute("confirm", id = "confirm1"); execute("confirm", id = "confirm2")
        assertEquals(1, sent); assertEquals("", rows.getValue(code).body)
    }
    @Test fun ambiguousModemResultIsNeverAutomaticallyResent() = runTest {
        draft(); throwAfterSubmission = true
        assertTrue(execute("confirm").contains("待核对"))
        execute("confirm", id = "again"); assertEquals(1, sent)
    }
    @Test fun expiredAndCancelledDraftsCannotSubmit() = runTest {
        draft(); now += 120_001
        assertTrue(execute("confirm").contains("过期")); assertEquals(0, sent)
        now -= 120_001; execute("cancel"); execute("confirm"); assertEquals(0, sent)
        assertEquals("", rows.getValue(code).body)
    }
    @Test fun revocationModeTenantAndEpochChangesBlockOldConfirmations() = runTest {
        draft()
        val original = config
        for (changed in listOf(original.copy(users = listOf(admin.copy(role = FeishuRole.NORMAL))), original.copy(users = listOf(admin.copy(enabled = false))),
            original.copy(accessControlEnabled = false), original.copy(bridgeEnabled = false), original.copy(bridgeTenant = "other"), original.copy(noticeEpoch = 1))) {
            config = changed
            execute("confirm")
            assertEquals(0, sent)
        }
    }
    @Test fun disabledSendingOrChangedDefaultSimNeverCallsModem() = runTest {
        draft(); config = config.copy(remoteSmsEnabled = false)
        try { execute("confirm"); fail() } catch (_: IllegalStateException) { }
        config = config.copy(remoteSmsEnabled = true); sub = 2
        try { execute("confirm"); fail() } catch (_: IllegalStateException) { }
        assertEquals(0, sent)
    }
    @Test fun ordinaryUsersAndInvalidDestinationsCannotCreateDrafts() = runTest {
        assertTrue(execute("send", "13800000000 hello", actor = "ou_other0001").contains("权限不足"))
        try { execute("send", "12 hello"); fail() } catch (_: IllegalArgumentException) { }
        assertTrue(rows.isEmpty()); assertEquals(0, sent)
    }
    @Test fun serviceShortCodesAlsoRequireExplicitConfirmation() = runTest {
        assertTrue(execute("send", "10086 test").contains("/confirm $code"))
        assertEquals("10086", rows.getValue(code).recipient); assertEquals(0, sent)
        execute("confirm"); assertEquals(1, sent)
    }
    @Test fun permissionChangesDuringPreparationPreventDraftCreation() = runTest {
        revokeDuringPreparation = true
        try { draft(); fail() } catch (_: IllegalStateException) { }
        assertTrue(rows.isEmpty()); assertEquals(0, sent)
    }
    @Test fun previewUsesRedactionButOriginalBodyIsSubmitted() = runTest {
        config = config.copy(redactCodes = true)
        val preview = draft(); assertFalse(preview.contains("测试短信123456")); assertTrue(preview.contains("••••"))
        assertTrue(rows.getValue(code).body.contains("123456"))
        execute("confirm"); assertTrue(lastSentBody.contains("123456"))
    }
}
