package io.github.openlever.opensms.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.SubscriptionManager
import io.github.openlever.opensms.OpenSmsApp
import io.github.openlever.opensms.work.BotNoticeScheduler
import io.github.openlever.opensms.work.DeliveryScheduler
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

class SmsReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION") // The legacy extra can be Int or Long, so use the untyped Bundle getter.
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val app = context.applicationContext as OpenSmsApp
        val config = app.settings.current
        if (!config.monitoring || config.storageError) return
        val sim = runCatching {
            val extras = intent.extras
            SmsSubscription.fromBroadcast(extras?.get(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX), extras?.get("subscription"))
        }.getOrNull() ?: return
        if (!SmsSubscription.accepts(config, sim)) return
        val parts = runCatching { Telephony.Sms.Intents.getMessagesFromIntent(intent) }.getOrNull() ?: return
        if (parts.isEmpty()) return
        val pending = goAsync()
        app.appScope.launch {
            try {
                withTimeout(8_000) {
                    val first = parts.first()
                    val stored = app.repository.receive(first.displayOriginatingAddress.orEmpty(),
                        parts.joinToString("") { it.displayMessageBody.orEmpty() }, first.timestampMillis, sim)
                    if (stored) {
                        DeliveryScheduler.enqueue(app)
                        BotNoticeScheduler.enqueue(app)
                    }
                }
            } catch (_: Exception) {
                android.util.Log.e("OpenSMS", "短信存储或任务调度失败，请检查设备存储与应用状态")
            } finally { pending.finish() }
        }
    }
}
