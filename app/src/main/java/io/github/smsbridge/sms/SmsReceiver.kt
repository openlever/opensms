package io.github.smsbridge.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import io.github.smsbridge.SmsBridgeApp
import io.github.smsbridge.work.DeliveryScheduler
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val app = context.applicationContext as SmsBridgeApp
        if (!app.settings.current.monitoring) return
        val parts = runCatching { Telephony.Sms.Intents.getMessagesFromIntent(intent) }.getOrNull() ?: return
        if (parts.isEmpty()) return
        val pending = goAsync()
        app.appScope.launch {
            try {
                withTimeout(8_000) {
                    val first = parts.first()
                    val sim = intent.getIntExtra("android.telephony.extra.SUBSCRIPTION_INDEX",
                        intent.getIntExtra("subscription", -1))
                    app.repository.receive(first.displayOriginatingAddress.orEmpty(),
                        parts.joinToString("") { it.displayMessageBody.orEmpty() }, first.timestampMillis, sim)
                    DeliveryScheduler.enqueue(context)
                    io.github.smsbridge.work.BotNoticeScheduler.enqueue(context)
                }
            } catch (_: Exception) {
                android.util.Log.e("SmsBridge", "短信存储或任务调度失败，请检查设备存储与应用状态")
            } finally { pending.finish() }
        }
    }
}
