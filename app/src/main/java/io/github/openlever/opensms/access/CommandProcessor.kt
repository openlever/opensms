package io.github.openlever.opensms.access

import io.github.openlever.opensms.core.BotLanguage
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
        val en = current.botLanguage == BotLanguage.EN
        if (current.storageError || !current.accessControlEnabled || !current.bridgeEnabled) {
            return if (en) "Bot access service is disabled." else "飞书权限服务已关闭。"
        }
        val grant = current.users.singleOrNull { it.openId == command.actorId && it.enabled }
            ?: return if (en) "You are not authorized yet. Ask the device owner to add your open_id."
            else "当前用户尚未获得授权，请联系手机持有人添加 open_id。"
        val now = clock()
        if (command.createdAt !in (now - 5 * 60_000)..(now + 30_000)) {
            return if (en) "Request expired. Please send the command again." else "请求已过期，请重新发送命令。"
        }
        val admin = grant.role == FeishuRole.ADMIN
        if (command.kind in setOf("history", "delete", "monitor", "send", "sendstatus") && !admin) {
            return if (en) "Permission denied: this command is for Admins only." else "权限不足：此功能仅限管理员。"
        }
        val visible = lazySuspend { AccessPolicy.visible(grant, data.recent(now - AccessPolicy.WINDOW_MILLIS, now), now) }
        return when (command.kind) {
            "test" -> if (en) {
                "Connection test succeeded: Feishu/Lark → Android device → Feishu/Lark.\nRole: ${roleLabel(grant.role, true)}"
            } else {
                "连接测试成功：飞书 → 安卓设备直连 → 飞书。\n当前角色：${grant.role.label}"
            }
            "status" -> if (admin) {
                val stats = data.stats()
                if (en) {
                    "Role: Admin\nSMS monitoring: ${if (current.monitoring) "On" else "Off"}\nArchived: ${stats.total}, webhook failures: ${stats.failed}\nAuthorized users: ${current.users.count { it.enabled }}"
                } else {
                    "角色：管理员\n短信监听：${if (current.monitoring) "开启" else "关闭"}\n归档：${stats.total}，历史转发失败：${stats.failed}\n用户授权：${current.users.count { it.enabled }} 人"
                }
            } else if (en) {
                "Role: ${roleLabel(grant.role, true)}\nVisible SMS: ${visible().size}\nWindow: last 15 min, up to 5 messages"
            } else {
                "角色：${grant.role.label}\n当前可见短信：${visible().size} 条\n窗口：最近15分钟，最多5条"
            }
            "sms", "history" -> {
                if (!admin && command.kind == "history") {
                    return if (en) "Permission denied: this command is for Admins only." else "权限不足：此功能仅限管理员。"
                }
                val parts = if (command.kind == "history") command.argument.trim().split(Regex("\\s+"), limit = 2) else listOf("1", command.argument)
                val page = if (command.kind == "history") parts.firstOrNull()?.ifBlank { "1" }?.toIntOrNull() else 1
                if (page == null || page !in 1..1_000_000) {
                    return if (en) "Invalid page number. Usage: /history 1 [keyword]" else "页码无效。用法：/history 1 [关键词]"
                }
                val query = parts.getOrElse(1) { "" }.trim().take(200)
                val rows = if (admin) data.history(query, 5, (page - 1) * 5)
                    else visible().filter { query.isEmpty() || it.sender.contains(query, true) || it.body.contains(query, true) }
                val scope = if (admin) {
                    if (en) "Archive page $page; send /history ${page + 1} for more" else "历史第 $page 页；/history ${page + 1} 可继续"
                } else {
                    if (en) "Latest 5 visible SMS within the last 15 minutes" else "最近15分钟内可见的最新5条"
                }
                renderList(rows, scope, current)
            }
            "detail", "retry" -> {
                if (command.kind == "retry" && command.argument.isBlank()) {
                    val scope = if (en) "Refreshed query; permissions re-verified" else "重新查询；权限已重新检查"
                    return renderList(if (admin) data.history("", 5, 0) else visible(), scope, current)
                }
                val parts = command.argument.trim().split(Regex("\\s+"), limit = 2)
                val prefix = parts.firstOrNull().orEmpty()
                if (!Regex("[a-f0-9]{12,64}").matches(prefix)) {
                    return if (en) "Provide a message ID. Usage: /${command.kind} <msgId>" else "请输入短信ID。用法：/${command.kind} 短信ID"
                }
                val matches = if (admin) data.find(prefix) else visible().filter { it.id.startsWith(prefix) }
                if (matches.size != 1) {
                    return if (en) "Message is not visible, expired, or ID is ambiguous. Re-query and use the full ID."
                    else "记录不可见、已过期或ID不唯一，请重新查询后使用完整ID。"
                }
                val page = parts.getOrElse(1) { "1" }.toIntOrNull()
                    ?: return if (en) "Invalid content page number." else "内容页码无效。"
                renderDetail(matches.single(), page, current)
            }
            "send", "sendstatus" -> outgoing(command)
            "delete", "monitor" -> mutate(command, en)
            else -> if (en) {
                "Unknown command. Available: /sms, /detail, /retry, /test, /status; Admins also have /history, /delete, /monitor, /send, /sendstatus."
            } else {
                "未知命令。支持 /sms、/detail、/retry、/test、/status；管理员另可 /history、/delete、/monitor。"
            }
        }
    }

    private suspend fun mutate(command: RemoteCommand, en: Boolean): String {
        // Recheck access before returning even a previously completed mutation's receipt.
        val prior = data.receipt(command.id)
        if (prior != null && prior.actorId != command.actorId) {
            return if (en) "Request identity mismatch." else "请求身份不匹配。"
        }
        if (prior?.state in setOf("executed", "posted")) return prior!!.outcome
        if (prior?.state == "executing") {
            return if (en) "Previous action was interrupted; outcome uncertain. Check on device — delete will not auto-retry."
            else "上次操作中断，结果不确定，请在手机端核对；不会自动重复删除。"
        }
        data.updateReceipt(command.id, "executing", "")
        val result = if (command.kind == "monitor") {
            when (command.argument.trim().lowercase()) {
                "on" -> if (monitor(true)) {
                    if (en) "SMS monitoring enabled for the selected SIM. Reopen the app if the ongoing notification needs restoring."
                    else "已开启所选 SIM 的短信监听。常驻通知如需恢复，请在手机端操作。"
                } else {
                    if (en) "Select a SIM to monitor in OpenSMS Settings on the phone first."
                    else "请先在手机端「设置」选择要监听的 SIM。"
                }
                "off" -> {
                    monitor(false)
                    if (en) "SMS monitoring turned off. Bot access service remains online for archive queries."
                    else "短信监听已关闭。飞书权限服务仍在线，可查询历史。"
                }
                else -> if (en) "Usage: /monitor on or /monitor off" else "用法：/monitor on 或 /monitor off"
            }
        } else {
            val prefix = command.argument.trim()
            if (!Regex("[a-f0-9]{12,64}").matches(prefix)) {
                if (en) "Usage: /delete <msgId>" else "用法：/delete 短信ID"
            } else {
                val rows = data.find(prefix)
                if (rows.size != 1) {
                    if (en) "Message not found or ID is not unique." else "短信不存在或ID不唯一。"
                } else if (rows.single().status == DeliveryState.SENDING) {
                    if (en) "Message is currently sending. Please try again shortly." else "短信正在发送，请稍后操作。"
                } else {
                    data.delete(rows.single().id)
                    if (en) "Deleted local OpenSMS copy; system SMS inbox and sent chat messages are unaffected."
                    else "已删除本应用副本；系统短信和飞书已发消息不受影响。"
                }
            }
        }
        data.updateReceipt(command.id, "executed", result)
        return result
    }

    private fun renderList(records: List<SmsRecord>, scope: String, config: RelaySettings): String {
        val en = config.botLanguage == BotLanguage.EN
        if (records.isEmpty()) return if (en) "$scope\nNo visible SMS." else "$scope\n没有可见短信。"
        return buildString {
            appendLine(scope)
            records.forEach { record ->
                if (en) {
                    appendLine("\nID: ${record.id}")
                    appendLine("Sender: ${record.sender} · ${time(record.receivedAt)}")
                    appendLine("Title: ${mask(AccessPolicy.title(record), config).take(120)}")
                    appendLine(mask(record.body, config).take(240))
                    appendLine("Detail: /detail ${record.id.take(12)}")
                } else {
                    appendLine("\nID：${record.id}")
                    appendLine("发送者：${record.sender} · ${time(record.receivedAt)}")
                    appendLine("标题：${mask(AccessPolicy.title(record), config).take(120)}")
                    appendLine(mask(record.body, config).take(240))
                    appendLine("详情：/detail ${record.id.take(12)}")
                }
            }
        }
    }

    private fun renderDetail(record: SmsRecord, page: Int, config: RelaySettings): String {
        val en = config.botLanguage == BotLanguage.EN
        val pages = splitText(mask(record.body, config))
        if (page !in 1..pages.size) {
            return if (en) "Content page out of range: 1–${pages.size}." else "内容页码超出范围：1–${pages.size}。"
        }
        return if (en) {
            "ID: ${record.id}\nSender: ${record.sender}\nTime: ${time(record.receivedAt)}\nPage $page/${pages.size}\n${pages[page - 1]}" +
                if (page < pages.size) "\nNext page: /detail ${record.id.take(12)} ${page + 1}" else ""
        } else {
            "ID：${record.id}\n发送者：${record.sender}\n时间：${time(record.receivedAt)}\n内容第$page/${pages.size}页\n${pages[page - 1]}" +
                if (page < pages.size) "\n下一页：/detail ${record.id.take(12)} ${page + 1}" else ""
        }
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
        private fun roleLabel(role: FeishuRole, en: Boolean): String = if (!en) role.label else when (role) {
            FeishuRole.ADMIN -> "Admin"
            FeishuRole.NORMAL -> "Standard"
            FeishuRole.RESTRICTED -> "Restricted"
        }
        private fun mask(value: String, config: RelaySettings) = if (config.redactCodes) RelayRules.redact(value) else value
        private fun time(value: Long) = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(value))
    }
}

private fun <T> lazySuspend(block: suspend () -> T): suspend () -> T {
    var cached: T? = null
    return { cached ?: block().also { cached = it } }
}
