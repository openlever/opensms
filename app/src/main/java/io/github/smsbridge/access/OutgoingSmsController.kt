package io.github.smsbridge.access

import io.github.smsbridge.core.RelayRules
import io.github.smsbridge.data.*
import java.util.UUID

interface SmsOutboxStore {
    suspend fun byCommand(id: String): OutgoingSms?
    suspend fun get(token: String): OutgoingSms?
    suspend fun insert(value: OutgoingSms)
    suspend fun claim(token: String, now: Long): Boolean
    suspend fun submitted(token: String, state: String, result: String)
    suspend fun cancel(token: String): Boolean
}

data class SmsPreparation(val subscriptionId: Int, val partCount: Int)
interface PhoneSms {
    fun prepare(recipient: String, body: String): SmsPreparation
    fun send(value: OutgoingSms, stillAllowed: () -> Boolean)
}

class OutgoingSmsController(
    private val config: () -> RelaySettings,
    private val store: SmsOutboxStore,
    private val phone: PhoneSms,
    private val clock: () -> Long = System::currentTimeMillis,
    private val token: () -> String = { UUID.randomUUID().toString().replace("-", "").take(16) },
) {
    suspend fun execute(command: RemoteCommand): String {
        val current = config()
        if (!authorized(current, command.actorId)) return "权限不足：此功能仅限当前已授权管理员。"
        if (command.createdAt !in (clock() - 300_000)..(clock() + 30_000)) return "请求已过期，请重新发送。"
        if (command.kind == "send") {
            store.byCommand(command.id)?.let {
                if (it.actorId != command.actorId || it.appId != current.bridgeAppId || it.tenant != current.bridgeTenant || it.epoch != current.noticeEpoch)
                    return "任务身份已变化，请重新发送命令。"
                return preview(it, current)
            }
            check(current.remoteSmsEnabled) { "手机端未开启管理员发短信，请由持有人开启并授予发送短信权限。" }
            val parts = command.argument.trim().split(Regex("\\s+"), limit = 2)
            val recipient = parts.firstOrNull().orEmpty()
            val body = parts.getOrElse(1) { "" }
            require(Regex("(?:\\+[1-9][0-9]{6,14}|[0-9]{3,15})").matches(recipient)) { "用法：/send 号码 正文；支持3–15位号码或服务短号，国际号码使用+区号。" }
            require(body.isNotBlank() && body.length <= 1000 && body.none { it.isISOControl() && it != '\n' && it != '\r' && it != '\t' }) { "短信正文需为1–1000字，无控制字符。" }
            val prepared = phone.prepare(recipient, body)
            check(config() == current) { "配置或权限已变化，请重新发送命令。" }
            val row = OutgoingSms(token(), command.id, command.actorId, current.bridgeAppId, current.bridgeTenant,
                current.noticeEpoch, recipient, body, clock(), clock() + 120_000, prepared.subscriptionId, prepared.partCount)
            store.insert(row)
            return preview(store.byCommand(command.id) ?: row, current)
        }
        val code = command.argument.trim().lowercase()
        if (!Regex("[a-f0-9]{16}").matches(code)) return "用法：/${command.kind} 16位确认码"
        val row = store.get(code)?.takeIf { it.actorId == command.actorId && it.appId == current.bridgeAppId &&
            it.tenant == current.bridgeTenant && it.epoch == current.noticeEpoch } ?: return "任务不存在或无权访问。"
        return when (command.kind) {
            "sendstatus" -> status(row)
            "cancel" -> if (store.cancel(code)) "发送已取消\n任务：$code" else status(store.get(code) ?: row)
            "confirm" -> {
                if (row.state != "awaiting") return status(row)
                if (clock() > row.expiresAt) return "确认已过期，请重新使用 /send 创建预览。"
                check(current.remoteSmsEnabled) { "手机端已关闭发短信，未提交。" }
                val prepared = phone.prepare(row.recipient, row.body)
                check(prepared.subscriptionId == row.subscriptionId && prepared.partCount == row.partCount) { "默认SIM或分段已变化，请取消后重新 /send。" }
                check(config() == current) { "配置或权限已变化，未提交。" }
                if (!store.claim(code, clock())) return status(store.get(code) ?: row)
                try {
                    phone.send(row) { config() == current && authorized(config(), command.actorId) && config().remoteSmsEnabled }
                    store.submitted(code, "submitted", "已提交手机，等待系统分段发送回执；不会自动重发")
                } catch (_: Exception) {
                    // The call may have reached the modem before failing. Never automatically repeat it.
                    store.submitted(code, "uncertain", "提交结果不确定，请核对手机与运营商记录；不会自动重发")
                }
                status(store.get(code) ?: row)
            }
            else -> "未知短信发送命令。"
        }
    }
    private fun authorized(value: RelaySettings, actor: String) = value.accessControlEnabled && value.bridgeEnabled &&
        !value.storageError && value.bridgeTenant.isNotBlank() && value.users.singleOrNull { it.openId == actor }?.let { it.enabled && it.role == FeishuRole.ADMIN } == true
    private fun preview(row: OutgoingSms, current: RelaySettings): String {
        if (row.state != "awaiting") return status(row)
        if (clock() > row.expiresAt) return "确认已过期，请重新 /send。"
        val body = if (current.redactCodes) RelayRules.redact(row.body) else row.body
        return "确认发送手机短信\n号码：${row.recipient}\nSIM订阅ID：${row.subscriptionId}\n分段：${row.partCount}（可能产生运营商费用）\n\n$body\n\n实际发送你输入的原文；预览遵守当前脱敏设置。\n两分钟内确认：/confirm ${row.token}\n取消：/cancel ${row.token}\n查询：/sendstatus ${row.token}"
    }
    private fun status(row: OutgoingSms) = "短信发送任务\n任务：${row.token}\n号码：${row.recipient}\n状态：${io.github.smsbridge.sms.OutgoingSmsResults.label(row.state)}\n${row.result}\n查询：/sendstatus ${row.token}"
}
