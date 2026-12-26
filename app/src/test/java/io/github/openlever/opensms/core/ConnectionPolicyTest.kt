package io.github.openlever.opensms.core

import io.github.openlever.opensms.access.FeishuRole
import io.github.openlever.opensms.access.FeishuUserGrant
import io.github.openlever.opensms.data.RelaySettings
import org.junit.Assert.*
import org.junit.Test

class ConnectionPolicyTest {
    private val webhook = "https://open.feishu.cn/open-apis/bot/v2/hook/00000000-1111-2222-3333-444444444444"
    private val grant = FeishuUserGrant("ou_admin0001", role = FeishuRole.ADMIN)
    private val app = RelaySettings(monitoring = true, autoForward = true, bridgeEnabled = true,
        bridgeAppId = "cli_example00001", botAppSecret = "example-secret-00000000", bridgeTenant = "tenant1",
        webhook = webhook, secret = "example", users = listOf(grant))

    @Test fun existingEncryptedFlagRetainsBothLegacyChoices() {
        assertEquals(ConnectionMode.APP_LONG_CONNECTION, RelaySettings().connectionMode)
        assertEquals(ConnectionMode.GROUP_WEBHOOK, RelaySettings(accessControlEnabled = false).connectionMode)
    }
    @Test fun switchingToWebhookPausesBothChannelsWithoutErasingRolesOrCredentials() {
        val next = ConnectionPolicy.switch(app, ConnectionMode.GROUP_WEBHOOK)
        assertEquals(ConnectionMode.GROUP_WEBHOOK, next.connectionMode)
        assertFalse(next.autoForward); assertFalse(next.bridgeEnabled)
        assertEquals(app.users, next.users); assertEquals(app.botAppSecret, next.botAppSecret)
        assertEquals(app.webhook, next.webhook); assertEquals(app.secret, next.secret)
        assertTrue(next.monitoring); assertFalse(ConnectionPolicy.canForward(next))
    }
    @Test fun returningToLongConnectionNeverAutomaticallyResumesEitherSender() {
        val group = app.copy(accessControlEnabled = false)
        val next = ConnectionPolicy.switch(group, ConnectionMode.APP_LONG_CONNECTION)
        assertTrue(next.accessControlEnabled); assertFalse(next.bridgeEnabled); assertFalse(next.autoForward)
        assertFalse(ConnectionPolicy.canForward(next)); assertEquals(group.users, next.users)
    }
    @Test fun reselectingCurrentModePreservesRunningState() {
        assertSame(app, ConnectionPolicy.switch(app, ConnectionMode.APP_LONG_CONNECTION))
        val group = app.copy(accessControlEnabled = false)
        assertSame(group, ConnectionPolicy.switch(group, ConnectionMode.GROUP_WEBHOOK))
        assertTrue(ConnectionPolicy.canForward(group))
    }
    @Test fun webhookSendingRequiresSelectedModeMonitoringOptInValidTargetAndReadableSettings() {
        val group = app.copy(accessControlEnabled = false)
        assertTrue(ConnectionPolicy.canForward(group))
        assertFalse(ConnectionPolicy.canForward(app))
        assertFalse(ConnectionPolicy.canForward(group.copy(monitoring = false)))
        assertFalse(ConnectionPolicy.canForward(group.copy(autoForward = false)))
        assertFalse(ConnectionPolicy.canForward(group.copy(storageError = true)))
        assertFalse(ConnectionPolicy.canForward(group.copy(webhook = "https://untrusted.example/hook")))
    }
    @Test fun readinessChecksTheSelectedCredentialsAndBrokenStorageCannotChangeMode() {
        assertTrue(ConnectionPolicy.configured(app))
        assertFalse(ConnectionPolicy.configured(app.copy(botAppSecret = "")))
        assertTrue(ConnectionPolicy.configured(app.copy(accessControlEnabled = false, botAppSecret = "")))
        assertFalse(ConnectionPolicy.configured(app.copy(accessControlEnabled = false, webhook = "")))
        assertFalse(ConnectionPolicy.configured(app.copy(storageError = true)))
        assertThrows(IllegalArgumentException::class.java) { ConnectionPolicy.switch(app.copy(storageError = true), ConnectionMode.GROUP_WEBHOOK) }
    }
    @Test fun regionEndpointsAndStoredEnumDefaultsAreStrictAndBackwardCompatible() {
        assertEquals(FeishuRegion.FEISHU_CN, RelaySettings().bridgeRegion)
        assertEquals(BotLanguage.ZH, RelaySettings().botLanguage)
        assertEquals(FeishuRegion.FEISHU_CN, FeishuRegion.fromStored(""))
        assertEquals(FeishuRegion.LARK_GLOBAL, FeishuRegion.fromStored("LARK_GLOBAL"))
        assertEquals(BotLanguage.ZH, BotLanguage.fromStored("unknown"))
        assertEquals(BotLanguage.EN, BotLanguage.fromStored("EN"))
        assertTrue(FeishuRegion.FEISHU_CN.matchesWebSocketHost("msg-frontier.feishu.cn"))
        assertFalse(FeishuRegion.FEISHU_CN.matchesWebSocketHost("feishu.cn"))
        assertFalse(FeishuRegion.FEISHU_CN.matchesWebSocketHost("msg-frontier.feishu.cn.evil.test"))
        assertTrue(FeishuRegion.LARK_GLOBAL.matchesWebSocketHost("msg-frontier.larksuite.com"))
        assertFalse(FeishuRegion.LARK_GLOBAL.matchesWebSocketHost("msg-frontier.feishu.cn"))
    }
}
