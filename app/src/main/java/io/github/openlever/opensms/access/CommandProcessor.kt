package io.github.openlever.opensms.access

import io.github.openlever.opensms.core.RelayRules
import io.github.openlever.opensms.data.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class RemoteCommand(val id: String, val actorId: String, val kind: String, val argument: String, val createdAt: Long)

interface AccessData {
    suspend fun recent(since: Long, now: Long): List<SmsRecord>
    suspend fun history(query: String, limit: Int, offset: Int): List<SmsRecord>
    suspend fun find(prefix: String): List<SmsRecord>
    suspend fun stats(): MessageStats
    suspend fun delete(id: String)
    suspend fun receipt(id: String): CommandReceipt?
    suspend fun updateReceipt(id: String, state: String, outcome: String)
}

class CommandProcessor(
    private val config: () -> RelaySettings,
    private val data: AccessData,
    private val monitor: suspend (Boolean) -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
    private val outgoing: suspend (RemoteCommand) -> String = { "当前未配置手机短信发送。" },
) {
    suspend fun execute(command: RemoteCommand): String {
        val current = config()
        if (current.storageError || !current.accessControlEnabled || !current.bridgeEnabled) return "飞书权限服务已关闭。"
        val grant = current.users.singleOrNull { it.openId == command.actorId && it.enabled }
            ?: return "当前用户尚未获得授权，请联系手机持有人添加 open_id。"
        val now = clock()
        if (command.createdAt !in (now - 5 * 60_000)..(now + 30_000)) return "请求已过期，请重新发送命令。"
        val admin = grant.role == FeishuRole.ADMIN
        if (command.kind in setOf("history", "delete", "monitor", "send", "sendstatus") && !admin) return "权限不足：此功能仅限管理员。"
        val visible = lazySuspend { AccessPolicy.visible(grant, data.recent(now - AccessPolicy.WINDOW_MILLIS, now), now) }
        return when (command.kind) {
            "test" -> "连接测试成功：飞书 → 安卓设备直连 → 飞书。\n当前角色：${grant.role.label}"
            "status" -> if (admin) {
                val stats = data.stats()
                "角色：管理员\n短信监听：${if (current.monitoring) "开启" else "关闭"}\n归档：${stats.total}，历史转发失败：${stats.failed}\n用户授权：${current.users.count { it.enabled }} 人"
            } else "角色：${grant.role.label}\n当前可见短信：${visible().size} 条\n窗口：最近15分钟，最多5条"
            "sms", "history" -> {
                if (!admin && command.kind == "history") return "权限不足：此功能仅限管理员。"
                val parts = if (command.kind == "history") command.argument.trim().split(Regex("\\s+"), limit = 2) else listOf("1", command.argument)
                val page = if (command.kind == "history") parts.firstOrNull()?.ifBlank { "1" }?.toIntOrNull() else 1
                if (page == null || page !in 1..1_000_000) return "页码无效。用法：/history 1 [关键词]"
                val query = parts.getOrElse(1) { "" }.trim().take(200)
                val rows = if (admin) data.history(query, 5, (page - 1) * 5)
                    else visible().filter { query.isEmpty() || it.sender.contains(query, true) || it.body.contains(query, true) }
                renderList(rows, if (admin) "历史第 $page 页；/history ${page + 1} 可继续" else "最近15分钟内可见的最新5条", current)
            }
            "detail", "retry" -> {
                if (command.kind == "retry" && command.argument.isBlank()) {
                    return renderList(if (admin) data.history("", 5, 0) else visible(), "重新查询；权限已重新检查", current)
                }
                val parts = command.argument.trim().split(Regex("\\s+"), limit = 2)
                val prefix = parts.firstOrNull().orEmpty()
                if (!Regex("[a-f0-9]{12,64}").matches(prefix)) return "请输入短信ID。用法：/${command.kind} 短信ID"
                val matches = if (admin) data.find(prefix) else visible().filter { it.id.startsWith(prefix) }
                if (matches.size != 1) return "记录不可见、已过期或ID不唯一，请重新查询后使用完整ID。"
                val page = parts.getOrElse(1) { "1" }.toIntOrNull() ?: return "内容页码无效。"
                renderDetail(matches.single(), page, current)
            }
            "send", "sendstatus" -> outgoing(command)
            "delete", "monitor" -> mutate(command)
            else -> "未知命令。支持 /sms、/detail、/retry、/test、/status；管理员另可 /history、/delete、/monitor。"
        }
    }

    private suspend fun mutate(command: RemoteCommand): String {
        // Recheck access before returning even a previously completed mutation's receipt.
        val prior = data.receipt(command.id)
        if (prior != null && prior.actorId != command.actorId) return "请求身份不匹配。"
        if (prior?.state in setOf("executed", "posted")) return prior!!.outcome
        if (prior?.state == "executing") return "上次操作中断，结果不确定，请在手机端核对；不会自动重复删除。"
        data.updateReceipt(command.id, "executing", "")
        val result = if (command.kind == "monitor") {
            when (command.argument.trim().lowercase()) {
                "on" -> if (monitor(true)) "已开启所选 SIM 的短信监听。常驻通知如需恢复，请在手机端操作。"
                    else "请先在手机端「设置」选择要监听的 SIM。"
                "off" -> { monitor(false); "短信监听已关闭。飞书权限服务仍在线，可查询历史。" }
                else -> "用法：/monitor on 或 /monitor off"
            }
        } else {
            val prefix = command.argument.trim()
            if (!Regex("[a-f0-9]{12,64}").matches(prefix)) "用法：/delete 短信ID"
            else {
                val rows = data.find(prefix)
                if (rows.size != 1) "短信不存在或ID不唯一。"
                else if (rows.single().status == DeliveryState.SENDING) "短信正在发送，请稍后操作。"
                else { data.delete(rows.single().id); "已删除本应用副本；系统短信和飞书已发消息不受影响。" }
            }
        }
        data.updateReceipt(command.id, "executed", result)
        return result
    }

    private fun renderList(records: List<SmsRecord>, scope: String, config: RelaySettings): String {
        if (records.isEmpty()) return "$scope\n没有可见短信。"
        return buildString {
            appendLine(scope)
            records.forEach { record ->
                appendLine("\nID：${record.id}")
                appendLine("发送者：${record.sender} · ${time(record.receivedAt)}")
                appendLine("标题：${mask(AccessPolicy.title(record), config).take(120)}")
                appendLine(mask(record.body, config).take(240))
                appendLine("详情：/detail ${record.id.take(12)}")
            }
        }
    }

    private fun renderDetail(record: SmsRecord, page: Int, config: RelaySettings): String {
        val pages = splitText(mask(record.body, config))
        if (page !in 1..pages.size) return "内容页码超出范围：1–${pages.size}。"
        return "ID：${record.id}\n发送者：${record.sender}\n时间：${time(record.receivedAt)}\n内容第$page/${pages.size}页\n${pages[page - 1]}" +
            if (page < pages.size) "\n下一页：/detail ${record.id.take(12)} ${page + 1}" else ""
    }

    companion object {
        fun splitText(value: String): List<String> {
            if (value.isEmpty()) return listOf("")
            val pages = mutableListOf<String>()
            var start = 0; var index = 0; var bytes = 0
            while (index < value.length) {
                val point = value.codePointAt(index)
                val length = String(Character.toChars(point)).toByteArray(Charsets.UTF_8).size
                if (bytes + length > 2400) { pages += value.substring(start, index); start = index; bytes = 0 }
                bytes += length; index += Character.charCount(point)
            }
            pages += value.substring(start)
            return pages
        }
        private fun mask(value: String, config: RelaySettings) = if (config.redactCodes) RelayRules.redact(value) else value
        private fun time(value: Long) = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(value))
    }
}

private fun <T> lazySuspend(block: suspend () -> T): suspend () -> T {
    var cached: T? = null
    return { cached ?: block().also { cached = it } }
}
