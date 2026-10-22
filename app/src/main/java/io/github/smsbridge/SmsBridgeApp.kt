package io.github.smsbridge

import android.app.Application
import androidx.room.Room
import io.github.smsbridge.data.*
import io.github.smsbridge.network.FeishuClient
import io.github.smsbridge.work.DeliveryScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class SmsBridgeApp : Application() {
    val routingLock = kotlinx.coroutines.sync.Mutex()
    val deliveryLock = kotlinx.coroutines.sync.Mutex()
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val settings by lazy { SettingsStore(this) }
    val database by lazy { Room.databaseBuilder(this, MessageDatabase::class.java, "sms_bridge.db")
        .addMigrations(MessageDatabase.MIGRATION_1_2, MessageDatabase.MIGRATION_2_3, MessageDatabase.MIGRATION_3_4, MessageDatabase.MIGRATION_4_5).build() }
    val repository by lazy { MessageRepository(this, database, settings, routingLock) }
    val feishu by lazy { FeishuClient() }
    val notifier by lazy { io.github.smsbridge.notify.AdminNotifier(this) }
    val outgoing by lazy { io.github.smsbridge.sms.AndroidOutgoingSms(this) }
    val bridge by lazy { io.github.smsbridge.access.BridgeSession(this) }

    override fun onCreate() {
        super.onCreate()
        DeliveryScheduler.install(this)
        DeliveryScheduler.enqueue(this)
        io.github.smsbridge.work.BotNoticeScheduler.install(this)
        io.github.smsbridge.work.BotNoticeScheduler.enqueue(this)
    }
}
