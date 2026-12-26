package io.github.openlever.opensms.sms

import android.Manifest
import android.app.PendingIntent
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.room.withTransaction
import io.github.openlever.opensms.OpenSmsApp
import io.github.openlever.opensms.access.*
import io.github.openlever.opensms.core.BotLanguage
import io.github.openlever.opensms.data.OutgoingSms
import io.github.openlever.opensms.notify.NoticePolicy
import io.github.openlever.opensms.work.BotNoticeScheduler
import kotlinx.coroutines.launch

class AndroidOutgoingSms(private val app: OpenSmsApp) {
    private val store = object : SmsOutboxStore {
        private val dao get() = app.database.outgoing()
        override suspend fun byCommand(id: String) = dao.byCommand(id)
        override suspend fun get(token: String) = dao.get(token)
        override suspend fun insert(value: OutgoingSms) = dao.insert(value) != -1L
        override suspend fun submitted(token: String, state: String, result: String) = dao.submitted(token, state, result)
    }
    private val phone = object : PhoneSms {
        override fun prepare(recipient: String, body: String): SmsPreparation {
            val en = app.settings.current.botLanguage == BotLanguage.EN
            check(app.packageManager.hasSystemFeature(if (Build.VERSION.SDK_INT >= 33) PackageManager.FEATURE_TELEPHONY_MESSAGING else PackageManager.FEATURE_TELEPHONY)) {
                if (en) "This device does not support sending SMS." else "当前设备不支持手机短信。"
            }
            check(ContextCompat.checkSelfPermission(app, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) {
                if (en) "SEND_SMS permission is not granted. Allow it inside OpenSMS on the phone." else "尚未获得SEND_SMS权限，请在手机应用内授权。"
            }
            val subscription = SubscriptionManager.getDefaultSmsSubscriptionId()
            check(SubscriptionManager.isValidSubscriptionId(subscription)) {
                if (en) "Select a valid default SMS SIM in Android system settings first." else "请先在手机系统设置中选择有效的默认发短信SIM。"
            }
            val count = manager(subscription).divideMessage(body).size
            check(count in 1..10) {
                if (en) "SMS exceeds 10 segments; shorten the message body." else "短信分段超出10段，请缩短正文。"
            }
            return SmsPreparation(subscription, count)
        }
        override fun send(value: OutgoingSms, stillAllowed: () -> Boolean) {
            val manager = manager(value.subscriptionId)
            val parts = manager.divideMessage(value.body)
            val sent = ArrayList<PendingIntent>()
            parts.indices.forEach { index ->
                val intent = Intent(app, SmsSentReceiver::class.java).setAction(ACTION_SENT)
                    .setData("opensms://sent/${value.token}/$index".toUri()).putExtra("token", value.token).putExtra("part", index)
                sent += PendingIntent.getBroadcast(app, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            }
            check(SubscriptionManager.getDefaultSmsSubscriptionId() == value.subscriptionId) { "默认SIM已变化，未提交" }
            check(stillAllowed()) { "权限已变化，取消提交" }
            if (parts.size == 1) manager.sendTextMessage(value.recipient, null, parts.single(), sent.single(), null)
            else manager.sendMultipartTextMessage(value.recipient, null, parts, sent, null)
        }
    }
    private val controller = OutgoingSmsController({ app.settings.current }, store, phone)
    suspend fun execute(command: RemoteCommand): String {
        val en = app.settings.current.botLanguage == BotLanguage.EN
        return try { controller.execute(command) }
        catch (_: SecurityException) {
            if (en) "Android denied SEND_SMS permission. Check installer and app permissions on the phone."
            else "系统拒绝发送短信权限，请在手机核对安装器与权限设置。"
        }
        catch (_: UnsupportedOperationException) {
            if (en) "This device does not support SMS sending." else "当前设备不支持该短信发送功能。"
        }
        catch (error: IllegalArgumentException) {
            error.message ?: if (en) "Invalid SMS arguments." else "短信参数无效。"
        }
        catch (error: IllegalStateException) {
            error.message ?: if (en) "SMS send requirements are not met." else "短信发送条件不满足。"
        }
    }
    @Suppress("DEPRECATION")
    private fun manager(id: Int): SmsManager = if (Build.VERSION.SDK_INT >= 31)
        app.getSystemService(SmsManager::class.java).createForSubscriptionId(id)
    else SmsManager.getSmsManagerForSubscriptionId(id)
    companion object { const val ACTION_SENT = "io.github.openlever.opensms.SMS_SENT" }
}

class SmsSentReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AndroidOutgoingSms.ACTION_SENT) return
        val app = context.applicationContext as OpenSmsApp
        val token = intent.getStringExtra("token") ?: return
        val part = intent.getIntExtra("part", -1)
        val code = resultCode
        val pending = goAsync()
        app.appScope.launch {
            try {
                app.database.withTransaction {
                    val dao = app.database.outgoing()
                    val row = dao.get(token) ?: return@withTransaction
                    val updated = OutgoingSmsResults.apply(row, part, code == android.app.Activity.RESULT_OK, code) ?: return@withTransaction
                    dao.update(updated)
                    val finished = updated.state in setOf("sent", "failed")
                    val config = app.settings.current
                    if (finished && row.appId == config.bridgeAppId && row.tenant == config.bridgeTenant && row.epoch == config.noticeEpoch && NoticePolicy.active(config)) {
                        app.database.notices().insert(NoticePolicy.notice(config, "sms_result", token, row.actorId, System.currentTimeMillis()))
                    }
                }
                BotNoticeScheduler.enqueue(app)
            } catch (_: Exception) { android.util.Log.e("OpenSMS", "无法记录系统短信发送回执，请在手机核对") }
            finally { pending.finish() }
        }
    }
}
