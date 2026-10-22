package io.github.smsbridge.sms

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
import io.github.smsbridge.work.DeliveryScheduler
import kotlinx.coroutines.launch

class MonitorService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as SmsBridgeApp
        if (intent?.action == ACTION_STOP) {
            app.appScope.launch {
                try {
                    app.settings.update { it.copy(monitoring = false) }
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } catch (_: Exception) {
                    android.util.Log.e("SmsBridge", "无法保存停止状态，请进入应用重试")
                }
            }
            return START_NOT_STICKY
        }
        if (!app.settings.current.monitoring) { stopSelf(); return START_NOT_STICKY }
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "短信监听状态", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "显示用户开启的短信接收与飞书通知状态" })
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, MonitorService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_bridge)
            .setContentTitle("短信桥正在监听")
            .setContentText("新短信将按你的规则处理 · 点击管理")
            .setContentIntent(open).setOngoing(true).setSilent(true)
            .addAction(android.R.drawable.ic_media_pause, "停止监听", stop).build()
        ServiceCompat.startForeground(this, 1001, notification,
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        DeliveryScheduler.enqueue(this)
        return START_STICKY
    }
    companion object {
        const val ACTION_STOP = "io.github.smsbridge.STOP_MONITOR"
        private const val CHANNEL = "monitor"
    }
}
