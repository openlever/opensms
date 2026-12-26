package io.github.openlever.opensms.access

import io.github.openlever.opensms.core.BotLanguage
import io.github.openlever.opensms.data.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class OutgoingSmsControllerTest {
    private var now = 2_000_000_000_000L
    private val admin = FeishuUserGrant("ou_admin0001", role = FeishuRole.ADMIN)
    private var config = RelaySettings(bridgeEnabled = true, bridgeAppId = "cli_example00001", bridgeTenant = "tenant", remoteSmsEnabled = true, users = listOf(admin), redactCodes = false)
    private val rows = mutableMapOf<String, OutgoingSms>()
    private var competingSubmitter = false
    private val store = object : SmsOutboxStore {
        override suspend fun byCommand(id: String) = rows.values.singleOrNull { it.commandId == id }
        override suspend fun get(token: String) = rows[token]
        override suspend fun insert(value: OutgoingSms): Boolean {
            if (byCommand(value.commandId) != null || rows.containsKey(value.token)) return false
            rows[value.token] = value
            return !competingSubmitter
        }
        override suspend fun submitted(token: String, state: String, result: String) { rows[token] = rows.getValue(token).copy(state = state, result = result) }
    }
    private var sent = 0
    private var lastSentBody = ""
    private var sub = 1
    private var throwAfterSubmission = false
    private var revokeDuringPreparation = false
    private var revokeBeforeSend = false
    private var changeSimBeforeSend = false
    private val phone = object : PhoneSms {
        override fun prepare(recipient: String, body: String): SmsPreparation {
            if (revokeDuringPreparation) config = config.copy(users = emptyList())
            return SmsPreparation(sub, 1)
        }
        override fun send(value: OutgoingSms, stillAllowed: () -> Boolean) {
            if (revokeBeforeSend) config = config.copy(users = emptyList())
            if (changeSimBeforeSend) sub++
            check(sub == value.subscriptionId && stillAllowed())
            assertEquals("", rows.getValue(value.token).body)
            assertEquals("submitting", rows.getValue(value.token).state)
            lastSentBody = value.body
            sent++
            if (throwAfterSubmission) error("modem timeout")
        }
    }
    private var nextToken = 1L
    private val taskId = "0000000000000001"
    private val controller = OutgoingSmsController({ config }, store, phone, { now }, { (nextToken++).toString(16).padStart(16, '0') })
    private suspend fun execute(kind: String, argument: String = taskId, id: String = kind, actor: String = admin.openId, createdAt: Long = now) =
        controller.execute(RemoteCommand(id, actor, kind, argument, createdAt))
    private suspend fun send(id: String = "send") = execute("send", "+8613800000000 测试短信123456", id)

    @Test fun singleSendCommandImmediatelySubmitsAndReturnsStatus() = runTest {
        val result = send()
        assertEquals(1, sent); assertTrue(result.contains("已提交")); assertTrue(result.contains("/sendstatus $taskId"))
        assertFalse(result.contains("/confirm")); assertFalse(result.contains("/cancel"))
        assertEquals("", rows.getValue(taskId).body)
    }
    @Test fun duplicateEventOrReplyRetryNeverSubmitsAgainEvenWhenArgumentsWereRedacted() = runTest {
        send(); execute("send", "", "send"); send()
        assertEquals(1, sent); assertEquals(1, rows.size)
    }
    @Test fun aNewSendMessageIsANewExplicitRequest() = runTest {
        send("message1"); send("message2")
        assertEquals(2, sent); assertEquals(2, rows.size)
    }
    @Test fun ambiguousSubmissionIsNotRepeatedByReplyRetry() = runTest {
        throwAfterSubmission = true
        assertTrue(send().contains("待核对"))
        send(); assertEquals(1, sent); assertEquals("uncertain", rows.getValue(taskId).state)
    }
    @Test fun expiredCommandsCannotSubmit() = runTest {
        assertTrue(execute("send", "10086 test", createdAt = now - 300_001).contains("过期"))
        assertTrue(rows.isEmpty()); assertEquals(0, sent)
    }
    @Test fun ordinaryDisabledAndUnboundIdentitiesCannotSend() = runTest {
        val original = config
        for (changed in listOf(original.copy(users = listOf(admin.copy(role = FeishuRole.NORMAL))), original.copy(users = listOf(admin.copy(enabled = false))),
            original.copy(accessControlEnabled = false), original.copy(bridgeEnabled = false), original.copy(bridgeTenant = ""), original.copy(storageError = true))) {
            config = changed
            assertTrue(send().contains("权限不足")); assertEquals(0, sent)
        }
        assertTrue(rows.isEmpty())
    }
    @Test fun disabledFeatureDoesNotSubmitButStatusRemainsAvailable() = runTest {
        config = config.copy(remoteSmsEnabled = false)
        try { send(); fail() } catch (_: IllegalStateException) { }
        assertTrue(rows.isEmpty()); assertEquals(0, sent)
        config = config.copy(remoteSmsEnabled = true); send(); config = config.copy(remoteSmsEnabled = false)
        assertTrue(execute("sendstatus").contains("已提交")); assertEquals(1, sent)
    }
    @Test fun invalidDestinationsAndBodiesCannotSubmit() = runTest {
        for (argument in listOf("12 test", "*123# test", "10086", "10086 " + "x".repeat(1001), "10086 test\u0001")) {
            try { execute("send", argument); fail() } catch (_: IllegalArgumentException) { }
        }
        assertTrue(rows.isEmpty()); assertEquals(0, sent)
    }
    @Test fun serviceShortCodesSendDirectly() = runTest {
        execute("send", "10086 test")
        assertEquals(1, sent); assertEquals("10086", rows.getValue(taskId).recipient)
    }
    @Test fun authorizationChangesDuringPreparationPreventSubmission() = runTest {
        revokeDuringPreparation = true
        try { send(); fail() } catch (_: IllegalStateException) { }
        assertTrue(rows.isEmpty()); assertEquals(0, sent)
    }
    @Test fun authorizationOrSimChangesImmediatelyBeforeDispatchDoNotCallModem() = runTest {
        changeSimBeforeSend = true; assertTrue(send().contains("待核对")); assertEquals(0, sent)
        changeSimBeforeSend = false; revokeBeforeSend = true
        assertTrue(send("another").contains("待核对")); assertEquals(0, sent)
    }
    @Test fun statusIsBoundToOriginalActorAppTenantAndEpoch() = runTest {
        send(); val original = config
        for (changed in listOf(original.copy(bridgeAppId = "other"), original.copy(bridgeTenant = "other"), original.copy(noticeEpoch = 1),
            original.copy(users = listOf(admin, admin.copy(openId = "ou_admin0002"))))) {
            config = changed
            val actor = if (changed.users.size == 2) "ou_admin0002" else admin.openId
            assertTrue(execute("sendstatus", actor = actor).contains("无权访问"))
        }
        assertEquals(1, sent)
    }
    @Test fun legacyDraftsAndRemovedCommandsNeverBecomeAutomaticSubmissions() = runTest {
        rows[taskId] = OutgoingSms(taskId, "send", admin.openId, config.bridgeAppId, config.bridgeTenant, 0, "10086", "old body", now, now + 120_000, 1, 1, state = "awaiting")
        assertTrue(send().contains("旧版任务未发送"))
        execute("confirm"); execute("cancel")
        assertEquals(0, sent)
    }
    @Test fun redactionDoesNotAlterTheActualOutgoingBody() = runTest {
        config = config.copy(redactCodes = true)
        send(); assertTrue(lastSentBody.contains("123456")); assertEquals("", rows.getValue(taskId).body)
    }
    @Test fun onlyTheAtomicInsertWinnerMayDispatch() = runTest {
        competingSubmitter = true
        assertTrue(send().contains("正在提交")); assertEquals(0, sent)
    }
    @Test fun englishBotLanguageRendersEnglishOutboundSmsReceipts() = runTest {
        config = config.copy(botLanguage = BotLanguage.EN)
        val result = send("send-en")
        assertTrue(result.contains("Outbound SMS Task"))
        assertTrue(result.contains("Submitted, awaiting carrier receipt"))
        assertTrue(result.contains("Submitted to phone"))
        config = config.copy(users = listOf(admin.copy(role = FeishuRole.NORMAL)))
        assertTrue(send("send-en-denied").contains("Permission denied"))
    }
}
