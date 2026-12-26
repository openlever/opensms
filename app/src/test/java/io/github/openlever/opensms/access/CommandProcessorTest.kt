package io.github.openlever.opensms.access

import io.github.openlever.opensms.core.BotLanguage
import io.github.openlever.opensms.core.RelayRules
import io.github.openlever.opensms.data.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class CommandProcessorTest {
    private val now = 2_000_000_000_000L
    private val admin = FeishuUserGrant("ou_admin0001", role = FeishuRole.ADMIN)
    private val normal = FeishuUserGrant("ou_normal001", role = FeishuRole.NORMAL)
    private val restricted = FeishuUserGrant("ou_limit0001", role = FeishuRole.RESTRICTED, bodyPattern = "订单")
    private var config = RelaySettings(bridgeEnabled = true, users = listOf(admin, normal, restricted), redactCodes = false,
        monitoredSubscriptionId = 1)
    private val data = FakeData((1..8).map { SmsRecord(RelayRules.hash("sms$it"), "sender", "内容$it${if (it % 2 == 0) "订单" else "广告"}", now - it * 1000, 1) }.toMutableList())
    private var monitored: Boolean? = null
    private val processor = CommandProcessor({ config }, data, { enabled ->
        if (enabled && config.monitoredSubscriptionId == null) false else {
            monitored = enabled
            true
        }
    }, { now })

    private suspend fun execute(actor: String, kind: String, argument: String = "", id: String = UUID.randomUUID().toString(), at: Long = now): String {
        data.receipts.putIfAbsent(id, CommandReceipt(id, actor, kind, argument, now))
        return processor.execute(RemoteCommand(id, actor, kind, argument, at))
    }

    @Test fun phoneSmsCommandsAreAlwaysAdminOnly() = runTest {
        for (kind in listOf("send", "sendstatus")) {
            assertTrue(execute(normal.openId, kind).contains("权限不足"))
            assertTrue(execute(restricted.openId, kind).contains("权限不足"))
        }
    }
    @Test fun allAssignedRolesCanTestAndRetryOnlyTheirVisibleRows() = runTest {
        for (user in config.users) assertTrue(execute(user.openId, "test").contains("连接测试成功"))
        val sixth = data.rows[5]
        assertTrue(execute(normal.openId, "retry", sixth.id).contains("不可见"))
        assertTrue(execute(admin.openId, "retry", sixth.id).contains(sixth.body))
        assertTrue(execute(restricted.openId, "retry", data.rows[0].id).contains("不可见"))
        assertTrue(execute(restricted.openId, "retry", data.rows[1].id).contains("订单"))
    }

    @Test fun searchCannotExpandNormalLatestFiveSet() = runTest {
        val result = execute(normal.openId, "sms", "内容6")
        assertTrue(result.contains("没有可见短信"))
        assertFalse(result.contains(data.rows[5].id))
        assertEquals(0, data.historyCalls)
    }

    @Test fun detailCannotRevealSixthRowAndHistoryIsAdminOnly() = runTest {
        assertTrue(execute(normal.openId, "detail", data.rows[5].id).contains("不可见"))
        assertTrue(execute(normal.openId, "history", "1").contains("权限不足"))
        assertTrue(execute(restricted.openId, "history", "1").contains("权限不足"))
        assertTrue(execute(admin.openId, "history", "2").contains(data.rows[5].body))
    }

    @Test fun retriesReevaluateTimeAndRevocation() = runTest {
        val record = data.rows.first()
        assertTrue(execute(normal.openId, "retry", record.id).contains(record.body))
        data.rows[0] = record.copy(receivedAt = now - 900_001)
        assertTrue(execute(normal.openId, "retry", record.id).contains("不可见"))
        config = config.copy(users = config.users.filterNot { it.openId == normal.openId })
        assertTrue(execute(normal.openId, "test").contains("尚未获得授权"))
    }

    @Test fun regexChangesApplyToSubsequentRetries() = runTest {
        val record = data.rows[1]
        assertTrue(execute(restricted.openId, "retry", record.id).contains("订单"))
        config = config.copy(users = config.users.map { if (it.openId == restricted.openId) it.copy(bodyPattern = "完全不同") else it })
        assertTrue(execute(restricted.openId, "retry", record.id).contains("不可见"))
    }

    @Test fun ordinaryStatusDoesNotExposeArchiveTotals() = runTest {
        assertFalse(execute(normal.openId, "status").contains("12345"))
        assertTrue(execute(admin.openId, "status").contains("12345"))
    }

    @Test fun deletionIsAdminOnlyAndDuplicateRequestDoesNotDeleteAgain() = runTest {
        val record = data.rows.first()
        assertTrue(execute(normal.openId, "delete", record.id).contains("权限不足"))
        val request = UUID.randomUUID().toString()
        assertTrue(execute(admin.openId, "delete", record.id, request).contains("已删除"))
        execute(admin.openId, "delete", record.id, request)
        assertEquals(1, data.deletions)
        config = config.copy(users = config.users.map { if (it.openId == admin.openId) it.copy(role = FeishuRole.NORMAL) else it })
        assertTrue(execute(admin.openId, "delete", record.id, request).contains("权限不足"))
    }

    @Test fun monitorIsAdminOnlyAndUnknownUserIsNotImplicitNormal() = runTest {
        assertTrue(execute(normal.openId, "monitor", "on").contains("权限不足"))
        assertNull(monitored)
        assertTrue(execute(admin.openId, "monitor", "on").contains("已开启"))
        assertEquals(true, monitored)
        assertTrue(execute("ou_unknown01", "test").contains("尚未获得授权"))
    }

    @Test fun monitorWithoutSelectedSimTellsAdminToChooseOnPhone() = runTest {
        config = config.copy(monitoredSubscriptionId = null)
        assertTrue(execute(admin.openId, "monitor", "on").contains("选择要监听的 SIM"))
        assertNull(monitored)
        assertTrue(execute(admin.openId, "monitor", "off").contains("已关闭"))
        assertEquals(false, monitored)
    }

    @Test fun expiredRequestsAndDisabledServiceFailClosed() = runTest {
        assertTrue(execute(admin.openId, "history", at = now - 300_001).contains("请求已过期"))
        config = config.copy(bridgeEnabled = false)
        assertTrue(execute(admin.openId, "sms").contains("已关闭"))
    }

    @Test fun allBodyPagesAreReachableWithoutSplittingUnicode() = runTest {
        val body = "订单🙂中文".repeat(2000)
        val pages = CommandProcessor.splitText(body)
        assertTrue(pages.size > 1)
        assertEquals(body, pages.joinToString(""))
        assertTrue(pages.all { it.toByteArray(Charsets.UTF_8).size <= 2400 })
    }

    @Test fun englishBotLanguageRendersEnglishCommandResponses() = runTest {
        config = config.copy(botLanguage = BotLanguage.EN)
        assertTrue(execute(admin.openId, "test").contains("Connection test succeeded"))
        assertTrue(execute(admin.openId, "status").contains("Role: Admin"))
        assertTrue(execute(normal.openId, "history", "1").contains("Permission denied"))
        assertTrue(execute("ou_unknown01", "test").contains("not authorized"))
        assertTrue(execute(normal.openId, "sms").contains("Latest 5 visible SMS"))
        assertTrue(execute(admin.openId, "monitor", "on").contains("SMS monitoring enabled"))
        assertTrue(execute(admin.openId, "delete", data.rows.first().id).contains("Deleted local OpenSMS copy"))
    }

    private class FakeData(val rows: MutableList<SmsRecord>) : AccessData {
        val receipts = mutableMapOf<String, CommandReceipt>()
        var historyCalls = 0
        var deletions = 0
        override suspend fun recent(since: Long, now: Long) = rows.filter { it.receivedAt in since..now }
        override suspend fun history(query: String, limit: Int, offset: Int): List<SmsRecord> {
            historyCalls++
            return rows.filter { it.body.contains(query, true) }.sortedByDescending { it.receivedAt }.drop(offset).take(limit)
        }
        override suspend fun find(prefix: String) = rows.filter { it.id.startsWith(prefix) }.take(2)
        override suspend fun stats() = MessageStats(total = 12345)
        override suspend fun delete(id: String) { deletions++; rows.removeAll { it.id == id } }
        override suspend fun receipt(id: String) = receipts[id]
        override suspend fun updateReceipt(id: String, state: String, outcome: String) {
            receipts[id]?.let { receipts[id] = it.copy(state = state, outcome = outcome) }
        }
    }
}
