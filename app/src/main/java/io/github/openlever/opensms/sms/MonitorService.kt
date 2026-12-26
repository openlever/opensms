package io.github.openlever.opensms.sms

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import io.github.openlever.opensms.MainActivity
import io.github.openlever.opensms.OpenSmsApp
import io.github.openlever.opensms.R
import io.github.openlever.opensms.ui.AppLocale
import io.github.openlever.opensms.work.DeliveryScheduler
import kotlinx.coroutines.launch

class MonitorService : Service() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as OpenSmsApp
        if (intent?.action == ACTION_STOP) {
            app.appScope.launch {
                try {
                    app.setSmsMonitoring(false)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } catch (_: Exception) {
                    android.util.Log.e("OpenSMS", "Failed to save stopped state; open the app and try again")
                }
            }
            return START_NOT_STICKY
        }
        if (!app.settings.current.monitoring) { stopSelf(); return START_NOT_STICKY }
        val localized = AppLocale.wrap(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, localized.getString(R.string.notif_channel_monitor_name), NotificationManager.IMPORTANCE_LOW)
                .apply { description = localized.getString(R.string.notif_channel_monitor_desc) }
        )
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, MonitorService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_opensms)
            .setContentTitle(localized.getString(R.string.notif_monitor_title))
            .setContentText(localized.getString(R.string.notif_monitor_text))
            .setContentIntent(open).setOngoing(true).setSilent(true)
            .addAction(android.R.drawable.ic_media_pause, localized.getString(R.string.notif_monitor_action_stop), stop).build()
        ServiceCompat.startForeground(this, 1001, notification,
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        DeliveryScheduler.enqueue(this)
        return START_STICKY
    }

    companion object {
        const val ACTION_STOP = "io.github.openlever.opensms.STOP_MONITOR"
        private const val CHANNEL = "monitor"
    }
}
