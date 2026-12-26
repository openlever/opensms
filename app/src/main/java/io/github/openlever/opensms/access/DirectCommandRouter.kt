package io.github.openlever.opensms.access

import io.github.openlever.opensms.core.BotLanguage
import io.github.openlever.opensms.data.CommandReceipt
import io.github.openlever.opensms.data.RelaySettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.util.UUID

internal interface DirectCommandStore {
    suspend fun insert(value: CommandReceipt)
    suspend fun pending(appId: String, now: Long, since: Long): List<CommandReceipt>
    suspend fun count(actor: String, since: Long): Int
    suspend fun totalCount(since: Long): Int
    suspend fun update(id: String, state: String)
    suspend fun attempted(id: String, retryAt: Long)
    suspend fun redact(id: String) {}
    suspend fun prune(cutoff: Long)
}

/** Only WS events from the trusted Feishu connection enter this router. No intent/broadcast accepts commands. */
internal class DirectCommandRouter(
    private val config: () -> RelaySettings,
    private val store: DirectCommandStore,
    private val execute: suspend (RemoteCommand) -> String,
    private val prepare: suspend (RelaySettings) -> Unit,
    private val send: suspend (RelaySettings, String, String, String, () -> Boolean) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val receiveLock = Mutex()
    suspend fun receive(payload: ByteArray) = receiveLock.withLock {
        val current = config()
        if (!active(current)) return@withLock
        val receipt = parse(payload, current, clock()) ?: return@withLock
        if (store.totalCount(clock() - 300_000) >= 1000 || store.count(receipt.actorId, clock() - 60_000) >= 12) return@withLock
        store.insert(receipt) // INSERT IGNORE and stable message UUID make SDK redelivery idempotent.
    }

    suspend fun deliver() {
        val start = config()
        if (!active(start)) return
        for (receipt in store.pending(start.bridgeAppId, clock(), clock() - 300_000)) {
            currentCoroutineContext().ensureActive()
            val current = config()
            if (!active(current) || current.bridgeAppId != receipt.originAppId) return
            if ((current.bridgeTenant.isNotEmpty() && current.bridgeTenant != receipt.tenantKey) ||
                (current.bridgeTenant.isEmpty() && receipt.kind !in SELF_COMMANDS)) {
                store.update(receipt.requestId, "discarded"); continue
            }
            store.attempted(receipt.requestId, clock() + (2_000L shl receipt.attempts.coerceIn(0, 7)).coerceAtMost(60_000))
            try {
                prepare(current) // Fetch credentials before reading SMS or deciding authorization.
                currentCoroutineContext().ensureActive()
                if (!samePolicy(current)) continue
                val en = current.botLanguage == BotLanguage.EN
                val text = when (receipt.kind) {
                    "whoami" -> if (en) {
                        "open_id: ${receipt.actorId}\ntenant_key: ${receipt.tenantKey}\nApp ID: ${receipt.originAppId}"
                    } else {
                        "open_id：${receipt.actorId}\ntenant_key：${receipt.tenantKey}\nApp ID：${receipt.originAppId}"
                    }
                    "help" -> if (en) HELP_EN else HELP
                    else -> execute(RemoteCommand(receipt.requestId, receipt.actorId, receipt.kind, receipt.argument, receipt.createdAt))
                }
                if (receipt.kind == "send") store.redact(receipt.requestId)
                currentCoroutineContext().ensureActive()
                if (!samePolicy(current) || clock() - receipt.createdAt > 300_000) continue
                send(current, receipt.actorId, text, receipt.requestId) { samePolicy(current) && clock() - receipt.createdAt <= 300_000 }
                store.update(receipt.requestId, "posted")
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { /* Metadata remains queued; the next attempt regenerates content under current policy. */ }
        }
        store.prune(clock() - 30L * 24 * 60 * 60_000)
    }
    private fun samePolicy(prior: RelaySettings) = config().copy(monitoring = prior.monitoring) == prior
    private fun active(value: RelaySettings) = value.bridgeEnabled && value.accessControlEnabled && !value.storageError

    companion object {
        val SELF_COMMANDS = setOf("whoami", "help")
        private val COMMANDS = SELF_COMMANDS + setOf("sms", "history", "detail", "retry", "test", "status", "delete", "monitor", "send", "sendstatus")
        const val HELP = "/whoami\n/sms [关键词]\n/detail 短信ID [内容页]\n/test\n/retry [短信ID]\n/status\n管理员另可 /history [页码] [关键词]、/delete 短信ID、/monitor on|off、/send 号码 正文、/sendstatus 任务ID。\n先由手机持有人绑定租户并添加 open_id；未登记用户不能访问短信。"
        const val HELP_EN = "/whoami\n/sms [keyword]\n/detail <msgId> [page]\n/test\n/retry [msgId]\n/status\nAdmins also have /history [page] [keyword], /delete <msgId>, /monitor on|off, /send <number> <text>, /sendstatus <taskId>.\nThe device owner must bind tenant_key and add your open_id first; unregistered users cannot access SMS."
        fun parse(payload: ByteArray, config: RelaySettings, now: Long): CommandReceipt? = runCatching {
            if (payload.size > FeishuFrame.MAX_BYTES) return null
            val json = JSONObject(payload.toString(Charsets.UTF_8))
            if (json.optString("schema") != "2.0") return null
            val header = json.getJSONObject("header")
            if (header.optString("event_type") != "im.message.receive_v1" || header.optString("app_id") != config.bridgeAppId) return null
            val tenant = header.optString("tenant_key")
            if (tenant.isBlank() || tenant.length > 128 || (config.bridgeTenant.isNotEmpty() && tenant != config.bridgeTenant)) return null
            val event = json.getJSONObject("event"); val sender = event.getJSONObject("sender"); val message = event.getJSONObject("message")
            if (sender.optString("sender_type") != "user" || message.optString("chat_type") != "p2p" || message.optString("message_type") != "text") return null
            if (sender.optString("tenant_key") != tenant) return null
            val actor = sender.getJSONObject("sender_id").optString("open_id")
            if (!AccessPolicy.validOpenId(actor)) return null
            val messageId = message.getString("message_id")
            if (!Regex("om_[A-Za-z0-9_-]{8,200}").matches(messageId)) return null
            val created = message.getString("create_time").toLongOrNull() ?: return null
            if (created !in (now - 300_000)..(now + 30_000)) return null
            val content = JSONObject(message.getString("content")).get("text") as? String ?: return null
            if (content.length !in 1..1100) return null
            val parts = content.trim().split(Regex("\\s+"), limit = 2)
            val kind = parts[0].removePrefix("/").lowercase(java.util.Locale.ROOT)
            if (kind !in COMMANDS || (config.bridgeTenant.isEmpty() && kind !in SELF_COMMANDS)) return null
            val argument = parts.getOrElse(1) { "" }.trim()
            if (argument.length > 1000) return null
            val id = UUID.nameUUIDFromBytes("${config.bridgeAppId}:$messageId".toByteArray()).toString()
            CommandReceipt(id, actor, kind, argument, created, originAppId = config.bridgeAppId, tenantKey = tenant)
        }.getOrNull()
    }
}
