package io.github.openlever.opensms.access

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
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class BotAccessService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var connection: Job? = null

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as OpenSmsApp
        if (intent?.action == ACTION_STOP) {
            scope.launch { runCatching { app.settings.update { it.copy(bridgeEnabled = false) } }; stopSelf() }
            return START_NOT_STICKY
        }
        val config = app.settings.current
        if (!config.bridgeEnabled || !config.accessControlEnabled || config.storageError) { stopSelf(); return START_NOT_STICKY }
        val localized = AppLocale.wrap(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("feishu-access", localized.getString(R.string.notif_channel_access_name), NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(this, 10, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 11, Intent(this, BotAccessService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, "feishu-access").setSmallIcon(R.drawable.ic_stat_opensms)
            .setContentTitle(localized.getString(R.string.notif_access_title))
            .setContentText(localized.getString(R.string.notif_access_text))
            .setOngoing(true).setSilent(true).setContentIntent(open)
            .addAction(android.R.drawable.ic_media_pause, localized.getString(R.string.notif_access_action_stop), stop).build()
        ServiceCompat.startForeground(this, 1002, notification,
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        if (connection?.isActive != true) connection = scope.launch {
            try { app.bridge.run { mutableState.value = it } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                mutableState.value = AppLocale.wrap(this@BotAccessService).getString(R.string.bridge_state_stopped)
                stopSelf()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        mutableState.value = ""
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "io.github.openlever.opensms.STOP_ACCESS"
        private val mutableState = MutableStateFlow("")
        val state = mutableState.asStateFlow()
    }
}
