package io.github.openlever.opensms.notify

import io.github.openlever.opensms.access.*
import io.github.openlever.opensms.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class NoticePolicyTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val now = ZonedDateTime.of(2026, 10, 23, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
    private val admin = FeishuUserGrant("ou_admin0001", role = FeishuRole.ADMIN)
    private val config = RelaySettings(bridgeEnabled = true, bridgeAppId = "cli_example00001", bridgeTenant = "tenant", users = listOf(admin,
        FeishuUserGrant("ou_normal001"), FeishuUserGrant("ou_limit0001", role = FeishuRole.RESTRICTED, bodyPattern = "x"), admin.copy(openId = "ou_disabled1", enabled = false)))
    @Test fun upgradeDefaultsEnableAdminNotificationsAndHeartbeatButNotSending() {
        assertTrue(RelaySettings().notifyAdmins); assertTrue(RelaySettings().heartbeatEnabled)
        assertEquals("09:00", RelaySettings().heartbeatTime); assertFalse(RelaySettings().remoteSmsEnabled)
        assertEquals(listOf(admin), NoticePolicy.administrators(config))
    }
    @Test fun dailyScheduleUsesLocalTimeAndNeverRunsEarly() {
        assertNull(NoticePolicy.dueDay(config, now - 1, zone))
        assertEquals("2026-10-23", NoticePolicy.dueDay(config, now, zone))
        assertEquals("2026-10-23", NoticePolicy.dueDay(config, now + 14 * 3_600_000, zone))
        assertEquals(86_400_000L, NoticePolicy.nextDelay(config, now, zone))
        assertEquals(1000L, NoticePolicy.nextDelay(config, now - 1000, zone))
        assertNull(NoticePolicy.dueDay(config.copy(heartbeatTime = "25:00"), now, zone))
    }
    @Test fun persistentIdsDeduplicatePerDateSmsRecipientAndIdentityEpoch() {
        val first = NoticePolicy.notice(config, "heartbeat", "2026-10-23", admin.openId, now)
        assertEquals(first.id, NoticePolicy.notice(config, "heartbeat", "2026-10-23", admin.openId, now + 1000).id)
        assertNotEquals(first.id, NoticePolicy.notice(config, "heartbeat", "2026-10-24", admin.openId, now).id)
        assertNotEquals(first.id, NoticePolicy.notice(config.copy(noticeEpoch = 1), "heartbeat", "2026-10-23", admin.openId, now).id)
    }
    @Test fun noticesRecheckRoleModeIdentityAndFlagsBeforeEveryAttempt() {
        val notice = NoticePolicy.notice(config, "sms", "sms-id", admin.openId, now)
        assertTrue(NoticePolicy.allowed(notice, config, now, zone))
        for (changed in listOf(config.copy(users = emptyList()), config.copy(users = listOf(admin.copy(role = FeishuRole.NORMAL))),
            config.copy(bridgeEnabled = false), config.copy(accessControlEnabled = false), config.copy(storageError = true),
            config.copy(bridgeAppId = "other"), config.copy(bridgeTenant = "other"), config.copy(noticeEpoch = 1), config.copy(notifyAdmins = false))) {
            assertFalse(NoticePolicy.allowed(notice, changed, now, zone))
        }
        assertFalse(NoticePolicy.allowed(notice, config, now + 86_400_001, zone))
        assertFalse(NoticePolicy.allowed(notice.copy(createdAt = now + 1), config, now, zone))
    }
    @Test fun oldHeartbeatIsNeverDeliveredAsTodaysReport() {
        val yesterday = NoticePolicy.notice(config, "heartbeat", "2026-10-22", admin.openId, now)
        assertFalse(NoticePolicy.allowed(yesterday, config, now, zone))
        val today = yesterday.copy(relatedId = "2026-10-23")
        assertTrue(NoticePolicy.allowed(today, config, now, zone))
        assertFalse(NoticePolicy.allowed(today, config.copy(heartbeatEnabled = false), now, zone))
    }
}
