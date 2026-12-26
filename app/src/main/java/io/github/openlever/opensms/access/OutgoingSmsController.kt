package io.github.openlever.opensms.access

import io.github.openlever.opensms.data.*
import java.util.UUID

interface SmsOutboxStore {
    suspend fun byCommand(id: String): OutgoingSms?
    suspend fun get(token: String): OutgoingSms?
    suspend fun insert(value: OutgoingSms): Boolean
    suspend fun submitted(token: String, state: String, result: String)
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
        if (command.kind == "sendstatus") {
            val id = command.argument.trim().lowercase()
            if (!Regex("[a-f0-9]{16}").matches(id)) return "用法：/sendstatus 结果卡片中的16位任务ID"
            return owned(store.get(id), current, command.actorId)?.let(::status) ?: "任务不存在或无权访问。"
        }
        if (command.kind != "send") return "请直接使用 /send 号码 正文；查询结果用 /sendstatus 任务ID。"
        store.byCommand(command.id)?.let {
            return owned(it, current, command.actorId)?.let(::status) ?: "任务身份已变化，请重新发送命令。"
        }
        check(current.remoteSmsEnabled) { "手机端未开启管理员发短信，请由持有人开启并授予发送短信权限。" }
        val parts = command.argument.trim().split(Regex("\\s+"), limit = 2)
        val recipient = parts.firstOrNull().orEmpty()
        val body = parts.getOrElse(1) { "" }
        require(Regex("(?:\\+[1-9][0-9]{6,14}|[0-9]{3,15})").matches(recipient)) { "用法：/send 号码 正文；支持3–15位号码或服务短号，国际号码使用+区号。" }
        require(body.isNotBlank() && body.length <= 1000 && body.none { it.isISOControl() && it != '\n' && it != '\r' && it != '\t' }) { "短信正文需为1–1000字，无控制字符。" }
        val prepared = phone.prepare(recipient, body)
        check(config() == current) { "配置或权限已变化，未提交。" }
        val row = OutgoingSms(token(), command.id, command.actorId, current.bridgeAppId, current.bridgeTenant,
            current.noticeEpoch, recipient, "", clock(), command.createdAt + 300_000, prepared.subscriptionId, prepared.partCount)
        // The unique command ID atomically chooses exactly one submitter. Never persist the SMS body.
        if (!store.insert(row)) return owned(store.byCommand(command.id), current, command.actorId)?.let(::status)
            ?: "未取得发送任务，请核对记录后重试。"
        try {
            phone.send(row.copy(body = body)) { config() == current && authorized(config(), command.actorId) && config().remoteSmsEnabled }
            store.submitted(row.token, "submitted", "已提交手机，等待系统分段发送回执；不会自动重发")
        } catch (_: Exception) {
            // The call may already have reached the modem. A replay must only return this receipt.
            store.submitted(row.token, "uncertain", "提交结果不确定，请核对手机与运营商记录；不会自动重发")
        }
        return status(store.get(row.token) ?: row)
    }
    private fun owned(row: OutgoingSms?, current: RelaySettings, actor: String) = row?.takeIf {
        it.actorId == actor && it.appId == current.bridgeAppId && it.tenant == current.bridgeTenant && it.epoch == current.noticeEpoch
    }
    private fun authorized(value: RelaySettings, actor: String) = value.accessControlEnabled && value.bridgeEnabled &&
        !value.storageError && value.bridgeTenant.isNotBlank() && value.users.singleOrNull { it.openId == actor }?.let { it.enabled && it.role == FeishuRole.ADMIN } == true
    private fun status(row: OutgoingSms): String {
        val result = if (row.state == "awaiting") "旧版任务未发送；如需发送，请重新输入 /send 号码 正文。" else row.result
        return "短信发送任务\n任务：${row.token}\n号码：${row.recipient}\n状态：${io.github.openlever.opensms.sms.OutgoingSmsResults.label(row.state)}\n$result\n查询：/sendstatus ${row.token}"
    }
}
