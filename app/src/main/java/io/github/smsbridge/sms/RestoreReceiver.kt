package io.github.smsbridge.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.smsbridge.work.DeliveryScheduler

class RestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)) return
        DeliveryScheduler.install(context)
        DeliveryScheduler.enqueue(context)
        io.github.smsbridge.work.BotNoticeScheduler.install(context)
        io.github.smsbridge.work.BotNoticeScheduler.enqueue(context)
    }
}
