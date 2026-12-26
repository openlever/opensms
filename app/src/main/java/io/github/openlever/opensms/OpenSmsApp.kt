package io.github.openlever.opensms

import android.app.Application
import androidx.room.Room
import io.github.openlever.opensms.data.*
import io.github.openlever.opensms.network.FeishuClient
import io.github.openlever.opensms.work.DeliveryScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.withLock

class OpenSmsApp : Application() {
    val routingLock = kotlinx.coroutines.sync.Mutex()
    val deliveryLock = kotlinx.coroutines.sync.Mutex()
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val settings by lazy { SettingsStore(this) }
    val database by lazy { Room.databaseBuilder(this, MessageDatabase::class.java, "opensms.db")
        .addMigrations(MessageDatabase.MIGRATION_1_2, MessageDatabase.MIGRATION_2_3, MessageDatabase.MIGRATION_3_4, MessageDatabase.MIGRATION_4_5).build() }
    val repository by lazy { MessageRepository(this, database, { settings.current }, routingLock) }
    val feishu by lazy { FeishuClient() }
    val notifier by lazy { io.github.openlever.opensms.notify.AdminNotifier(this) }
    val outgoing by lazy { io.github.openlever.opensms.sms.AndroidOutgoingSms(this) }
    val bridge by lazy { io.github.openlever.opensms.access.BridgeSession(this) }

    internal suspend fun setSmsMonitoring(enabled: Boolean): Boolean = routingLock.withLock {
        check(!settings.current.storageError) { "设置无法解密，请先恢复有效配置" }
        if (enabled && settings.current.monitoredSubscriptionId == null) return@withLock false
        settings.update { it.copy(monitoring = enabled) }
        true
    }

    override fun onCreate() {
        super.onCreate()
        DeliveryScheduler.install(this)
        DeliveryScheduler.enqueue(this)
        io.github.openlever.opensms.work.BotNoticeScheduler.install(this)
        io.github.openlever.opensms.work.BotNoticeScheduler.enqueue(this)
    }
}
