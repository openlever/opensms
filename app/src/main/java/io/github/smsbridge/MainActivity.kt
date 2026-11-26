package io.github.smsbridge

import android.Manifest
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
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.github.smsbridge.ui.BridgeApp
import io.github.smsbridge.ui.BridgeViewModel

class MainActivity : ComponentActivity() {
    private val model: BridgeViewModel by viewModels()
    private var permissionMessage by mutableStateOf("")
    private var permissionEpoch by mutableIntStateOf(0)
    private val receivePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionEpoch++
        if (granted) {
            model.setMonitoring(true)
            if (Build.VERSION.SDK_INT >= 33 && !hasPermission(Manifest.permission.POST_NOTIFICATIONS))
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else { permissionMessage = "未获得接收短信权限，请在应用设置中授权；安装器限制也可能导致无法授予。" }
    }
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionEpoch++
        if (!granted) permissionMessage = "通知权限未开启，可在应用设置中启用，以查看常驻监听状态。"
    }
    private val historyPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionEpoch++
        if (granted) model.importHistory()
        else permissionMessage = "读取短信权限未获得，历史短信无法导入；新短信监听使用独立权限。"
    }
    private val simListPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionEpoch++
        if (!granted) permissionMessage = "选择监听 SIM 需要电话权限来读取已启用的 SIM 列表。"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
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
