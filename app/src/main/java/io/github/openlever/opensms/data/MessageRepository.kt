package io.github.openlever.opensms.data

import androidx.room.withTransaction
import io.github.openlever.opensms.notify.NoticePolicy
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import io.github.openlever.opensms.core.BotLanguage
import io.github.openlever.opensms.core.RelayRules
import io.github.openlever.opensms.core.ConnectionPolicy
import io.github.openlever.opensms.network.FeishuCards
import io.github.openlever.opensms.sms.SmsSubscription
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class MessageRepository(private val context: Context, private val database: MessageDatabase, private val settings: () -> RelaySettings, private val routingLock: Mutex) {
    val dao get() = database.messages()
    suspend fun receive(sender: String, body: String, time: Long, sim: Int): Boolean = routingLock.withLock {
        val config = settings()
        if (!SmsSubscription.accepts(config, sim)) return@withLock false
        val allowed = RelayRules.matches(sender, body, config.senderRule, config.bodyRule)
        val state = when {
            !allowed -> DeliveryState.FILTERED
            ConnectionPolicy.canForward(config) -> DeliveryState.PENDING
            else -> DeliveryState.ARCHIVED
        }
        val record = SmsRecord(RelayRules.fingerprint(sender, body, time, sim), sender, body, System.currentTimeMillis(), sim, status = state)
        database.withTransaction {
            val inserted = dao.insert(record.copy(payload = payload(record, config), destinationHash = RelayRules.hash(config.webhook)))
            if (inserted != -1L && config.notifyAdmins && NoticePolicy.active(config)) {
                NoticePolicy.administrators(config).forEach { user ->
                    database.notices().insert(NoticePolicy.notice(config, "sms", record.id, user.openId, record.receivedAt))
                }
            }
            inserted != -1L
        }
    }

    suspend fun retry(id: String): Boolean = routingLock.withLock {
        val config = settings()
        require(!config.accessControlEnabled) { "权限模式下请在机器人私聊使用 /retry，避免向整个群公开短信" }
        require(config.monitoring && config.autoForward) { "请先开启监听和自动转发" }
        require(RelayRules.validWebhook(config.webhook)) { "请先保存有效的机器人地址" }
        val record = dao.get(id) ?: return@withLock false
        dao.retry(id, payload(record, config), RelayRules.hash(config.webhook)) > 0
    }

    suspend fun importInbox(): Int {
        check(ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) { "尚未授予读取历史短信权限" }
        var inserted = 0
        // Bound each user-requested import; repeated imports are idempotent.
        context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.SUBSCRIPTION_ID, Telephony.Sms.DATE_SENT),
            null, null, "${Telephony.Sms.DATE} DESC",
        )?.use { cursor ->
            var count = 0
            while (count < 1000 && cursor.moveToNext()) {
                count++
                val sender = cursor.getString(0).orEmpty()
                val body = cursor.getString(1).orEmpty()
                val time = cursor.getLong(2)
                val sim = if (cursor.isNull(3)) -1 else cursor.getInt(3)
                // Incoming PDU timestamps correspond to date_sent; provider date is local arrival time.
                val identityTime = cursor.getLong(4).takeIf { it > 0 } ?: time
                val record = SmsRecord(RelayRules.fingerprint(sender, body, identityTime, sim), sender, body, time, sim,
                    source = "import", isRead = true)
                if (dao.insert(record) != -1L) inserted++
            }
        } ?: error("系统未提供短信数据库")
        return inserted
    }

    private fun payload(record: SmsRecord, config: RelaySettings): String {
        val en = config.botLanguage == BotLanguage.EN
        val date = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss xxx").withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(record.receivedAt))
        val suffix = FeishuCards.truncationSuffix(config.botLanguage)
        return RelayRules.truncateUtf8(buildString {
            appendLine(config.prefix.ifBlank { "OpenSMS" })
            if (en) {
                appendLine("Device: ${config.deviceLabel}")
                appendLine("Sender: ${record.sender}")
                appendLine("Time: $date")
                appendLine("SIM ID: ${if (record.subscriptionId < 0) "Unknown" else record.subscriptionId.toString()}")
                appendLine("Message ID: ${record.id.take(12)}")
            } else {
                appendLine("设备：${config.deviceLabel}")
                appendLine("发送者：${record.sender}")
                appendLine("时间：$date")
                appendLine("订阅 ID：${if (record.subscriptionId < 0) "未知" else record.subscriptionId.toString()}")
                appendLine("消息 ID：${record.id.take(12)}")
            }
            appendLine()
            append(if (config.redactCodes) RelayRules.redact(record.body) else record.body)
        }, suffix = suffix)
    }
}
