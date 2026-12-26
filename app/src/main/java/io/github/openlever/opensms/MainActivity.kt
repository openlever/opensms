package io.github.openlever.opensms

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.github.openlever.opensms.ui.AppLocale
import io.github.openlever.opensms.ui.BridgeApp
import io.github.openlever.opensms.ui.BridgeViewModel

class MainActivity : ComponentActivity() {
    private val model: BridgeViewModel by viewModels()
    private var permissionMessage by mutableStateOf("")
    private var permissionEpoch by mutableIntStateOf(0)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    private val receivePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionEpoch++
        if (granted) {
            model.setMonitoring(true)
            if (Build.VERSION.SDK_INT >= 33 && !hasPermission(Manifest.permission.POST_NOTIFICATIONS))
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else { permissionMessage = getString(R.string.perm_sms_denied) }
    }
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionEpoch++
        if (!granted) permissionMessage = getString(R.string.perm_notification_denied)
    }
    private val historyPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionEpoch++
        if (granted) model.importHistory()
        else permissionMessage = getString(R.string.perm_history_denied)
    }
    private val simListPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionEpoch++
        if (!granted) permissionMessage = getString(R.string.perm_sim_denied)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var currentLanguage by remember { mutableStateOf(AppLocale.current(this)) }
            DisposableEffect(lifecycle) {
                val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) permissionEpoch++ }
                lifecycle.addObserver(observer)
                onDispose { lifecycle.removeObserver(observer) }
            }
            LaunchedEffect(permissionEpoch) { model.refreshSims() }
            BridgeApp(
                model = model,
                smsGranted = remember(permissionEpoch) { hasPermission(Manifest.permission.RECEIVE_SMS) },
                simListGranted = remember(permissionEpoch) { hasPermission(Manifest.permission.READ_PHONE_STATE) },
                notificationsGranted = remember(permissionEpoch) { NotificationManagerCompat.from(this).areNotificationsEnabled() },
                permissionMessage = permissionMessage,
                dismissPermissionMessage = { permissionMessage = "" },
                currentLanguage = currentLanguage,
                onSelectLanguage = { language ->
                    if (language != currentLanguage) {
                        currentLanguage = language
                        AppLocale.setLanguage(this, language)
                    }
                },
                onEnable = {
                    if (hasPermission(Manifest.permission.RECEIVE_SMS)) {
                        model.setMonitoring(true)
                        if (Build.VERSION.SDK_INT >= 33 && !hasPermission(Manifest.permission.POST_NOTIFICATIONS))
                            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else receivePermission.launch(Manifest.permission.RECEIVE_SMS)
                },
                onImport = {
                    if (hasPermission(Manifest.permission.READ_SMS)) model.importHistory()
                    else historyPermission.launch(Manifest.permission.READ_SMS)
                },
                onReadSims = {
                    if (hasPermission(Manifest.permission.READ_PHONE_STATE)) model.refreshSims()
                    else simListPermission.launch(Manifest.permission.READ_PHONE_STATE)
                },
                onAppSettings = { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName"))) },
                onBatterySettings = {
                    runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                        .onFailure { startActivity(Intent(Settings.ACTION_SETTINGS)) }
                },
            )
        }
    }

    private fun hasPermission(permission: String) = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
}
