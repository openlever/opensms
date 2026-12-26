package io.github.openlever.opensms.notify

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import io.github.openlever.opensms.OpenSmsApp
import io.github.openlever.opensms.access.FeishuDirectApi
import io.github.openlever.opensms.core.BotLanguage
import io.github.openlever.opensms.core.RelayRules
import io.github.openlever.opensms.data.*
import io.github.openlever.opensms.network.FeishuCards
import io.github.openlever.opensms.sms.OutgoingSmsResults
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class AdminNotifier(private val app: OpenSmsApp) {
    private val api = FeishuDirectApi()
    private val lock = Mutex()
    suspend fun tick() = lock.withLock {
        val dao = app.database.notices()
        val now = System.currentTimeMillis()
        app.database.outgoing().expire(now)
        app.database.outgoing().expireSubmitted(now - 3_600_000)
        dao.expire(now - 86_400_000)
        dao.prune(now - 30L * 86_400_000)
        app.database.outgoing().prune(now - 30L * 86_400_000)
        val config = app.settings.current
        if (!NoticePolicy.active(config)) return@withLock
        NoticePolicy.dueDay(config, now)?.let { day ->
            NoticePolicy.administrators(config).forEach { user -> dao.insert(NoticePolicy.notice(config, "heartbeat", day, user.openId, now)) }
        }
        // Keep known offline periods from consuming the finite delivery retry budget.
        val connectivity = app.getSystemService(ConnectivityManager::class.java)
        val network = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
        if (network?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) != true) return@withLock
        val deadline = now + 120_000
        for (notice in dao.due(now)) {
            currentCoroutineContext().ensureActive()
            if (System.currentTimeMillis() > deadline) break
            val latest = app.settings.current
            if (!NoticePolicy.allowed(notice, latest, System.currentTimeMillis())) { dao.finish(notice.id, "discarded"); continue }
            dao.attempted(notice.id, System.currentTimeMillis() + (2_000L shl notice.attempts.coerceIn(0, 7)).coerceAtMost(60_000))
            try {
                api.prepare(latest)
                if (app.settings.current != latest) continue
                val content = render(notice, latest)
                if (content == null) { dao.finish(notice.id, "discarded"); continue }
                api.send(latest, notice.actorId, content, notice.id) {
                    app.settings.current == latest && NoticePolicy.allowed(notice, app.settings.current, System.currentTimeMillis())
                }
                dao.finish(notice.id, "sent")
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { if (notice.attempts + 1 >= 8) dao.finish(notice.id, "failed") }
            delay(200)
        }
        dao.nextTime()?.let { io.github.openlever.opensms.work.BotNoticeScheduler.wake(app, (it - System.currentTimeMillis()).coerceAtLeast(1000)) }
    }
    private suspend fun render(notice: BotNotice, config: RelaySettings): String? {
        val en = config.botLanguage == BotLanguage.EN
        val suffix = FeishuCards.truncationSuffix(config.botLanguage)
        return when (notice.kind) {
            "sms" -> app.database.messages().get(notice.relatedId)?.let { row ->
                val body = if (config.redactCodes) RelayRules.redact(row.body) else row.body
                if (en) {
                    "New SMS Alert\nDevice: ${config.deviceLabel}\nSender: ${row.sender}\nTime: ${format(row.receivedAt)}\nID: ${row.id}\n\n${RelayRules.truncateUtf8(body, 5000, suffix)}\n\nFull detail: /detail ${row.id.take(12)}"
                } else {
                    "新短信通知\n设备：${config.deviceLabel}\n发送者：${row.sender}\n时间：${format(row.receivedAt)}\nID：${row.id}\n\n${RelayRules.truncateUtf8(body, 5000, suffix)}\n\n完整详情：/detail ${row.id.take(12)}"
                }
            }
            "heartbeat" -> app.database.messages().stats().first().let { stats ->
                if (en) {
                    "Daily Heartbeat · Device Online\nDevice: ${config.deviceLabel}\nScheduled: ${notice.relatedId} ${config.heartbeatTime} (device local time)\nReported: ${format(System.currentTimeMillis())}\nSMS monitoring: ${if (config.monitoring) "On" else "Off"}\nBot link: Active, send API reachable\nArchived SMS: ${stats.total}\nWebhook failures: ${stats.failed}\nAdmins: ${NoticePolicy.administrators(config).size}\n\nNo SMS body is included. Background scheduling or offline periods may delay reports."
                } else {
                    "每日心跳 · 设备在线\n设备：${config.deviceLabel}\n计划：${notice.relatedId} ${config.heartbeatTime}（手机本地时间）\n实际汇报：${format(System.currentTimeMillis())}\n短信监听：${if (config.monitoring) "开启" else "关闭"}\n飞书服务：已启用，发送接口可达\n短信归档：${stats.total} 条\n群历史发送失败：${stats.failed} 条\n管理员：${NoticePolicy.administrators(config).size} 人\n\n本消息不含短信正文。后台调度或断网可能使汇报延后。"
                }
            }
            "sms_result" -> app.database.outgoing().get(notice.relatedId)?.let { row ->
                val statusLabel = OutgoingSmsResults.label(row.state, config.botLanguage)
                val detail = OutgoingSmsResults.describe(row.result, config.botLanguage)
                if (en) {
                    "Outbound SMS Result\nTask: ${row.token}\nRecipient: ${row.recipient}\nStatus: $statusLabel\n$detail\n\nCheck: /sendstatus ${row.token}"
                } else {
                    "短信发送结果\n任务：${row.token}\n号码：${row.recipient}\n状态：$statusLabel\n$detail\n\n查询：/sendstatus ${row.token}"
                }
            }
            else -> null
        }
    }
    private fun format(time: Long) = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(time))
}
