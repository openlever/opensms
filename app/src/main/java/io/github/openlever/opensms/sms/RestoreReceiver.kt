package io.github.openlever.opensms.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.openlever.opensms.work.DeliveryScheduler

class RestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)) return
        DeliveryScheduler.install(context)
        DeliveryScheduler.enqueue(context)
        io.github.openlever.opensms.work.BotNoticeScheduler.install(context)
        io.github.openlever.opensms.work.BotNoticeScheduler.enqueue(context)
    }
}
