package io.github.openlever.opensms.notify

import io.github.openlever.opensms.access.FeishuRole
import io.github.openlever.opensms.data.*
import java.time.*
import java.util.UUID

object NoticePolicy {
    fun active(config: RelaySettings) = config.accessControlEnabled && config.bridgeEnabled && !config.storageError && config.bridgeTenant.isNotBlank()
    fun administrators(config: RelaySettings) = config.users.filter { it.enabled && it.role == FeishuRole.ADMIN }.distinctBy { it.openId }
    fun time(value: String): LocalTime {
        require(Regex("([01][0-9]|2[0-3]):[0-5][0-9]").matches(value)) { "心跳时间格式应为 HH:mm，例如09:00" }
        return LocalTime.parse(value)
    }
    fun dueDay(config: RelaySettings, now: Long, zone: ZoneId = ZoneId.systemDefault()): String? {
        if (!active(config) || !config.heartbeatEnabled) return null
        val local = Instant.ofEpochMilli(now).atZone(zone)
        val target = runCatching { time(config.heartbeatTime) }.getOrNull() ?: return null
        return local.toLocalDate().toString().takeIf { !local.toLocalTime().isBefore(target) }
    }
    fun nextDelay(config: RelaySettings, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val local = Instant.ofEpochMilli(now).atZone(zone)
        val time = runCatching { time(config.heartbeatTime) }.getOrDefault(LocalTime.of(9, 0))
        var target = local.toLocalDate().atTime(time).atZone(zone)
        if (!target.isAfter(local)) target = local.toLocalDate().plusDays(1).atTime(time).atZone(zone)
        return (target.toInstant().toEpochMilli() - now).coerceAtLeast(1000)
    }
    fun notice(config: RelaySettings, kind: String, relatedId: String, actor: String, now: Long): BotNotice {
        val id = UUID.nameUUIDFromBytes("${config.bridgeAppId}:${config.bridgeTenant}:${config.noticeEpoch}:$kind:$relatedId:$actor".toByteArray()).toString()
        return BotNotice(id, kind, relatedId, actor, config.bridgeAppId, config.bridgeTenant, config.noticeEpoch, now)
    }
    fun allowed(value: BotNotice, config: RelaySettings, now: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean =
        active(config) && value.appId == config.bridgeAppId && value.tenant == config.bridgeTenant && value.epoch == config.noticeEpoch &&
            value.createdAt in (now - 86_400_000)..now && administrators(config).any { it.openId == value.actorId } && when (value.kind) {
                "sms" -> config.notifyAdmins
                "heartbeat" -> dueDay(config, now, zone) == value.relatedId
                "sms_result" -> true
                else -> false
            }
}
