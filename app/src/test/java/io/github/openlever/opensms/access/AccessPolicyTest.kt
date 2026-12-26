package io.github.openlever.opensms.access

import io.github.openlever.opensms.data.SmsRecord
import io.github.openlever.opensms.data.RelaySettings
import org.junit.Assert.*
import org.junit.Test

class AccessPolicyTest {
    private val now = 2_000_000_000_000L
    private fun sms(index: Int, body: String = "消息$index", age: Long = index * 1000L) =
        SmsRecord(index.toString(), "sender", body, now - age, 1)
    private val normal = FeishuUserGrant("ou_normal001")

    @Test fun administratorCanReadMoreThanFiveAndOldHistory() {
        val rows = (1..20).map { sms(it, age = it * 86_400_000L) }
        assertEquals(20, AccessPolicy.visible(normal.copy(role = FeishuRole.ADMIN), rows, now).size)
    }

    @Test fun normalSeesOnlyLatestFiveAndExcludesFutureAndExpired() {
        val rows = (1..8).map { sms(it) } + sms(99, age = 900_001) + sms(100, age = -1)
        assertEquals(listOf("1", "2", "3", "4", "5"), AccessPolicy.visible(normal, rows, now).map { it.id })
    }

    @Test fun fifteenMinuteBoundaryIsInclusive() {
        assertEquals(1, AccessPolicy.visible(normal, listOf(sms(1, age = 900_000), sms(2, age = 900_001)), now).size)
    }

    @Test fun restrictedFiltersBeforeLimitAndMatchesTitleOrBody() {
        val restricted = normal.copy(role = FeishuRole.RESTRICTED, titlePattern = "^订单", bodyPattern = "付款成功")
        val rows = (1..10).map { sms(it, "无关广告") } + (11..20).map { sms(it, "订单通知\n详情") } + sms(21, "通知\n付款成功")
        assertEquals(listOf("11", "12", "13", "14", "15"), AccessPolicy.visible(restricted, rows, now).map { it.id })
        assertEquals("21", AccessPolicy.visible(restricted, listOf(sms(21, "通知\n付款成功")), now).single().id)
    }

    @Test fun titleUsesLiteralFirstLineIncludingAnEmptyLine() {
        val restricted = normal.copy(role = FeishuRole.RESTRICTED, titlePattern = "^订单")
        assertTrue(AccessPolicy.visible(restricted, listOf(sms(1, "广告\n订单详情")), now).isEmpty())
        assertTrue(AccessPolicy.visible(restricted, listOf(sms(2, "\n订单详情")), now).isEmpty())
        assertEquals(1, AccessPolicy.visible(restricted, listOf(sms(3, "订单详情\n广告")), now).size)
    }

    @Test fun missingInvalidAndDisabledGrantsFailClosed() {
        val rows = listOf(sms(1, "订单"))
        assertTrue(AccessPolicy.visible(null, rows, now).isEmpty())
        assertTrue(AccessPolicy.visible(normal.copy(enabled = false), rows, now).isEmpty())
        assertTrue(AccessPolicy.visible(normal.copy(role = FeishuRole.RESTRICTED), rows, now).isEmpty())
        assertTrue(AccessPolicy.visible(normal.copy(role = FeishuRole.RESTRICTED, titlePattern = "订单", bodyPattern = "["), rows, now).isEmpty())
    }

    @Test fun unsupportedRegexIsRejectedBeforeSaving() {
        assertThrows(IllegalArgumentException::class.java) { AccessPolicy.validate(normal.copy(role = FeishuRole.RESTRICTED, bodyPattern = "(?<=a)b")) }
        assertThrows(IllegalArgumentException::class.java) { AccessPolicy.validate(normal.copy(role = FeishuRole.RESTRICTED)) }
        AccessPolicy.validate(normal.copy(role = FeishuRole.RESTRICTED, bodyPattern = "(?i)bank|订单"))
    }

    @Test fun directConfigRequiresRealCredentialsButAllowsTenantBootstrap() {
        val config = RelaySettings(bridgeAppId = "cli_example0001", botAppSecret = "example-secret-00000000")
        BridgeSession.validateConfig(config)
        assertThrows(IllegalArgumentException::class.java) { BridgeSession.validateConfig(config.copy(botAppSecret = "")) }
        assertThrows(IllegalArgumentException::class.java) { BridgeSession.validateConfig(config.copy(bridgeAppId = "other")) }
        assertThrows(IllegalArgumentException::class.java) { BridgeSession.validateConfig(config.copy(bridgeTenant = "bad tenant")) }
    }
}
