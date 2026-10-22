package io.github.smsbridge.access

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import io.github.smsbridge.MainActivity
import io.github.smsbridge.R
import io.github.smsbridge.SmsBridgeApp
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class BotAccessService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var connection: Job? = null
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as SmsBridgeApp
        if (intent?.action == ACTION_STOP) {
            scope.launch { runCatching { app.settings.update { it.copy(bridgeEnabled = false) } }; stopSelf() }
            return START_NOT_STICKY
        }
        val config = app.settings.current
        if (!config.bridgeEnabled || !config.accessControlEnabled || config.storageError) { stopSelf(); return START_NOT_STICKY }
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("feishu-access", "飞书用户权限服务", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 10, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 11, Intent(this, BotAccessService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, "feishu-access").setSmallIcon(R.drawable.ic_bridge)
            .setContentTitle("飞书机器人直连运行中").setContentText("管理员通知、每日心跳与授权私聊 · 点击管理")
            .setOngoing(true).setSilent(true).setContentIntent(open).addAction(android.R.drawable.ic_media_pause, "停止服务", stop).build()
        ServiceCompat.startForeground(this, 1002, notification,
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        if (connection?.isActive != true) connection = scope.launch {
            try { app.bridge.run { mutableState.value = it } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { mutableState.value = "直连已停止，请在应用内恢复连接"; stopSelf() }
        }
        return START_STICKY
    }
    override fun onDestroy() {
        scope.cancel(); mutableState.value = "服务未运行；点击开启或恢复连接"; super.onDestroy()
    }
    companion object {
        const val ACTION_STOP = "io.github.smsbridge.STOP_ACCESS"
        private val mutableState = MutableStateFlow("服务未运行；点击开启或恢复连接")
        val state = mutableState.asStateFlow()
    }
}
