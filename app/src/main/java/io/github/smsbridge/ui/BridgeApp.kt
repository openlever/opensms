package io.github.smsbridge.ui

import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.smsbridge.BuildConfig
import io.github.smsbridge.core.ConnectionMode
import io.github.smsbridge.core.ConnectionPolicy
import io.github.smsbridge.core.RelayRules
import io.github.smsbridge.data.*
import io.github.smsbridge.notify.NoticePolicy
import io.github.smsbridge.sms.ActiveSim
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val TAB_OVERVIEW = 0
private const val TAB_MESSAGES = 1
private const val TAB_CONNECTIONS = 2
private const val TAB_ACCESS = 3
private const val TAB_SETTINGS = 4

private data class Destination(
    val title: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
)

private val destinations = listOf(
    Destination("概览", Icons.Outlined.Dashboard, Icons.Filled.Dashboard),
    Destination("短信", Icons.Outlined.Sms, Icons.Filled.Sms),
    Destination("机器人", Icons.Outlined.SmartToy, Icons.Filled.SmartToy),
    Destination("权限", Icons.Outlined.AdminPanelSettings, Icons.Filled.AdminPanelSettings),
    Destination("设置", Icons.Outlined.Settings, Icons.Filled.Settings),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BridgeApp(
    model: BridgeViewModel,
    smsGranted: Boolean,
    simListGranted: Boolean,
    notificationsGranted: Boolean,
    permissionMessage: String,
    dismissPermissionMessage: () -> Unit,
    onEnable: () -> Unit,
    onImport: () -> Unit,
    onReadSims: () -> Unit,
    onAppSettings: () -> Unit,
    onBatterySettings: () -> Unit,
) = BridgeTheme {
    val config by model.settings.collectAsStateWithLifecycle()
    val stats by model.stats.collectAsStateWithLifecycle()
    val messages by model.messages.collectAsStateWithLifecycle()
    val query by model.query.collectAsStateWithLifecycle()
    val filter by model.filter.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val sims by model.sims.collectAsStateWithLifecycle()
    val bridgeState by model.bridgeState.collectAsStateWithLifecycle()

    val simId = config.monitoredSubscriptionId
    val simLabel = sims?.firstOrNull { it.subscriptionId == simId }?.label ?: simId?.let { "订阅 ID $it" }
    val simAvailable = simId != null && sims?.any { it.subscriptionId == simId } != false

    var selected by rememberSaveable { mutableIntStateOf(TAB_OVERVIEW) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var consent by rememberSaveable { mutableStateOf(false) }
    var importConfirm by rememberSaveable { mutableStateOf(false) }
    var showBoundarySheet by rememberSaveable { mutableStateOf(false) }
    var showBotGuideSheet by rememberSaveable { mutableStateOf(false) }
    var showCommandSheet by rememberSaveable { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }

    LaunchedEffect(model) { model.notices.collect { snack.showSnackbar(it) } }

    val toggle: (Boolean) -> Unit = { enabled ->
        when {
            !enabled -> model.setMonitoring(false)
            simAvailable -> consent = true
            else -> selected = TAB_SETTINGS
        }
    }

    val openInboxWithFilter: (String) -> Unit = { stateFilter ->
        model.filter.value = stateFilter
        selected = TAB_MESSAGES
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        val useRail = maxWidth >= 600.dp
        Row(Modifier.fillMaxSize()) {
            if (useRail) {
                NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Spacer(Modifier.height(8.dp))
                    destinations.forEachIndexed { index, item ->
                        NavigationRailItem(
                            selected = selected == index,
                            onClick = { selected = index },
                            icon = {
                                NavIcon(
                                    icon = if (selected == index) item.selectedIcon else item.icon,
                                    showErrorDot = index == TAB_MESSAGES && stats.failed > 0,
                                )
                            },
                            label = { Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = MaterialTheme.colorScheme.surface,
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        title = {
                            when (selected) {
                                TAB_OVERVIEW -> Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(Icons.Outlined.Forum, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text("短信桥", style = MaterialTheme.typography.titleLarge)
                                    StatusPill(
                                        text = if (config.connectionMode == ConnectionMode.APP_LONG_CONNECTION) "长连接" else "群 Webhook",
                                        tone = BadgeTone.PRIMARY,
                                    )
                                }
                                TAB_MESSAGES -> Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text("短信归档", style = MaterialTheme.typography.titleLarge)
                                    StatusPill(
                                        text = "${stats.total} 条",
                                        tone = BadgeTone.NEUTRAL,
                                    )
                                }
                                TAB_CONNECTIONS -> Text("飞书连接", style = MaterialTheme.typography.titleLarge)
                                TAB_ACCESS -> Text("权限与通知", style = MaterialTheme.typography.titleLarge)
                                else -> Text("系统设置", style = MaterialTheme.typography.titleLarge)
                            }
                        },
                        actions = {
                            when (selected) {
                                TAB_OVERVIEW -> IconButton(onClick = { showBoundarySheet = true }) {
                                    Icon(Icons.Outlined.Info, contentDescription = "运行边界说明")
                                }
                                TAB_MESSAGES -> TextButton(
                                    enabled = !busy,
                                    onClick = { importConfirm = true },
                                    modifier = Modifier.padding(end = 4.dp),
                                ) {
                                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("导入")
                                }
                                TAB_CONNECTIONS -> TextButton(
                                    onClick = { showBotGuideSheet = true },
                                    modifier = Modifier.padding(end = 4.dp),
                                ) {
                                    Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("指南")
                                }
                                TAB_ACCESS -> TextButton(
                                    onClick = { showCommandSheet = true },
                                    modifier = Modifier.padding(end = 4.dp),
                                ) {
                                    Icon(Icons.Outlined.Terminal, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("命令")
                                }
                                TAB_SETTINGS -> IconButton(onClick = { showBoundarySheet = true }) {
                                    Icon(Icons.Outlined.Info, contentDescription = "运行边界与版本")
                                }
                            }
                        },
                    )
                },
                bottomBar = {
                    if (!useRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            tonalElevation = 0.dp,
                        ) {
                            destinations.forEachIndexed { index, item ->
                                NavigationBarItem(
                                    selected = selected == index,
                                    onClick = { selected = index },
                                    icon = {
                                        NavIcon(
                                            icon = if (selected == index) item.selectedIcon else item.icon,
                                            showErrorDot = index == TAB_MESSAGES && stats.failed > 0,
                                        )
                                    },
                                    label = { Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                )
                            }
                        }
                    }
                },
                snackbarHost = { SnackbarHost(snack) },
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding)) {
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (config.storageError) {
                        Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                            Notice("无法解密本机配置。监听已关闭，请重新保存机器人与规则。", true)
                        }
                    }
                    Crossfade(
                        targetState = selected,
                        animationSpec = tween(durationMillis = 160),
                        label = "tab-content",
                    ) { tab ->
                        when (tab) {
                            TAB_OVERVIEW -> Overview(
                                config = config,
                                stats = stats,
                                granted = smsGranted,
                                busy = busy,
                                simLabel = simLabel,
                                simAvailable = simAvailable,
                                bridgeState = bridgeState,
                                toggle = toggle,
                                openBot = { selected = TAB_CONNECTIONS },
                                openAccess = { selected = TAB_ACCESS },
                                openSettings = { selected = TAB_SETTINGS },
                                openInbox = openInboxWithFilter,
                                openAppSettings = onAppSettings,
                                openBoundary = { showBoundarySheet = true },
                            )
                            TAB_MESSAGES -> Messages(
                                records = messages,
                                stats = stats,
                                query = query,
                                filter = filter,
                                onQuery = { model.query.value = it },
                                onFilter = { model.filter.value = it },
                                open = { selectedId = it.id; model.markRead(it.id) },
                                importHistory = { importConfirm = true },
                            )
                            TAB_CONNECTIONS -> ConnectionsScreen(
                                model = model,
                                manageUsers = { selected = TAB_ACCESS },
                                openSettings = { selected = TAB_SETTINGS },
                                showGuide = showBotGuideSheet,
                                onDismissGuide = { showBotGuideSheet = false },
                            )
                            TAB_ACCESS -> FeishuAccessScreen(
                                model = model,
                                openConnections = { selected = TAB_CONNECTIONS },
                                showCommandSheet = showCommandSheet,
                                onDismissCommandSheet = { showCommandSheet = false },
                            )
                            else -> Preferences(
                                config = config,
                                busy = busy,
                                granted = smsGranted,
                                notifications = notificationsGranted,
                                sims = sims,
                                simListGranted = simListGranted,
                                simAvailable = simAvailable,
                                readSims = onReadSims,
                                selectSim = model::selectSim,
                                toggle = toggle,
                                save = model::save,
                                appSettings = onAppSettings,
                                battery = onBatterySettings,
                                importHistory = { importConfirm = true },
                                resume = model::resumeQueue,
                                openBoundary = { showBoundarySheet = true },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showBoundarySheet) {
        InfoBottomSheet(title = "运行边界与说明", onDismiss = { showBoundarySheet = false }) {
            if (Build.VERSION.SDK_INT >= 37) {
                InlineBanner(
                    text = "Android 17 对部分验证码短信增加最多三小时的广播和查询延迟，普通应用无法保证实时读取此类短信。",
                    tone = BadgeTone.ERROR,
                    icon = Icons.Outlined.WarningAmber,
                )
            }
            PanelCard {
                PanelHeader("后台运行与送达", Icons.Outlined.Shield)
                Text(
                    "长期接收依靠系统短信广播与持久化队列。部分手机需额外允许自启动和后台运行；重启后配置与队列保留，打开应用可恢复常驻通知。强行停止后需手动重新打开。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "离线发送受系统调度影响；网络超时重试可能重复送达，消息 ID 可用于核对。最低支持 Android 10，适配至 API 36。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            PanelCard {
                PanelHeader("隐私与本地存储", Icons.Outlined.Lock)
                Text(
                    "凭据与用户授权使用本机 Android Keystore 加密存储。本地数据库保存原始短信副本，数字脱敏仅作用于转发与通知内容；删除操作仅影响本应用副本。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                "短信桥 v${BuildConfig.VERSION_NAME} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                style = MaterialTheme.typography.labelMedium.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp),
            )
        }
    }

    if (consent) AlertDialog(
        onDismissRequest = { consent = false },
        icon = { Icon(Icons.Outlined.PrivacyTip, null) },
        title = { Text("开启短信监听") },
        text = {
            Text(
                "监听 ${simLabel.orEmpty()}。" + if (config.accessControlEnabled)
                    "新短信将保存在本机。${if (config.notifyAdmins) "开启直连并绑定租户后，将私聊通知已启用管理员。" else "管理员自动通知已关闭。"}已授权用户还可通过机器人在各自角色范围内私聊查询。通知和查询使用当前脱敏设置。"
                else if (config.autoForward && RelayRules.validWebhook(config.webhook))
                    "新收到的短信会保存在本机，并按已保存规则转发到机器人所在群。群内成员可看到转发内容；当前${if (config.redactCodes) "已开启" else "未开启"}数字脱敏。你可以随时停止。"
                else
                    "新收到的短信将保存在本应用的本地归档中。保存有效机器人地址并开启自动转发后，新短信将按规则发送到该群。"
            )
        },
        confirmButton = {
            TextButton(enabled = !busy && simAvailable, onClick = { consent = false; onEnable() }) {
                Text("同意并开启")
            }
        },
        dismissButton = { TextButton(onClick = { consent = false }) { Text("取消") } },
    )

    if (importConfirm) AlertDialog(
        onDismissRequest = { importConfirm = false },
        icon = { Icon(Icons.Outlined.Download, null) },
        title = { Text("导入历史短信") },
        text = { Text("手动导入会读取所有 SIM 的系统收件箱，最多保存最近 1000 条，跳过重复记录。导入只保存本地副本，不触发自动转发或通知。") },
        confirmButton = {
            TextButton(enabled = !busy, onClick = { importConfirm = false; onImport() }) {
                Text("授权并导入")
            }
        },
        dismissButton = { TextButton(onClick = { importConfirm = false }) { Text("取消") } },
    )

    if (permissionMessage.isNotEmpty()) AlertDialog(
        onDismissRequest = dismissPermissionMessage,
        icon = { Icon(Icons.Outlined.AdminPanelSettings, null) },
        title = { Text("权限提示") },
        text = { Text(permissionMessage) },
        confirmButton = {
            TextButton(onClick = { dismissPermissionMessage(); onAppSettings() }) { Text("应用设置") }
        },
        dismissButton = { TextButton(onClick = dismissPermissionMessage) { Text("知道了") } },
    )

    selectedId?.let { id ->
        val record = messages.firstOrNull { it.id == id }
        if (record != null) {
            MessageDetailSheet(
                record = record,
                busy = busy,
                allowGroupForward = !config.accessControlEnabled,
                dismiss = { selectedId = null },
                delete = { model.delete(id); selectedId = null },
                retry = { model.retry(id); selectedId = null },
            )
        } else {
            LaunchedEffect(id) { selectedId = null }
        }
    }
}

@Composable
private fun NavIcon(icon: ImageVector, showErrorDot: Boolean) {
    if (showErrorDot) {
        BadgedBox(badge = { Badge(containerColor = MaterialTheme.colorScheme.error) }) {
            Icon(icon, contentDescription = null)
        }
    } else {
        Icon(icon, contentDescription = null)
    }
}

@Composable
private fun Overview(
    config: RelaySettings,
    stats: MessageStats,
    granted: Boolean,
    busy: Boolean,
    simLabel: String?,
    simAvailable: Boolean,
    bridgeState: String,
    toggle: (Boolean) -> Unit,
    openBot: () -> Unit,
    openAccess: () -> Unit,
    openSettings: () -> Unit,
    openInbox: (String) -> Unit,
    openAppSettings: () -> Unit,
    openBoundary: () -> Unit,
) {
    val activeHealthy = config.monitoring && simAvailable && granted
    val activeBroken = config.monitoring && (!simAvailable || !granted)
    val heroContainer = when {
        activeHealthy -> MaterialTheme.colorScheme.primaryContainer
        activeBroken -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val heroContent = when {
        activeHealthy -> MaterialTheme.colorScheme.onPrimaryContainer
        activeBroken -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val configured = ConnectionPolicy.configured(config)
    val adminCount = NoticePolicy.administrators(config).size
    val channelBadge = when {
        !configured -> "待配置" to BadgeTone.WARNING
        config.accessControlEnabled && config.bridgeEnabled -> "直连已开启" to BadgeTone.POSITIVE
        config.accessControlEnabled -> "已配置 · 未启动" to BadgeTone.NEUTRAL
        config.autoForward -> "自动汇报已开" to BadgeTone.POSITIVE
        else -> "自动汇报已暂停" to BadgeTone.WARNING
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        val wide = maxWidth >= 680.dp

        val heroAndMetrics: @Composable ColumnScope.() -> Unit = {
            // 1. Compact Master Status Card
            Surface(
                shape = MaterialTheme.shapes.large,
                color = heroContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = heroContent.copy(alpha = 0.12f),
                            modifier = Modifier.size(44.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    when {
                                        activeHealthy -> Icons.Outlined.Sensors
                                        activeBroken -> Icons.Outlined.WarningAmber
                                        else -> Icons.Outlined.PauseCircle
                                    },
                                    contentDescription = null,
                                    tint = heroContent,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                when {
                                    config.monitoring && !simAvailable -> "所选 SIM 不可用"
                                    config.monitoring && granted -> "短信监听运行中"
                                    config.monitoring -> "需要短信权限"
                                    !simAvailable -> "请先选择监听 SIM"
                                    else -> "短信监听已暂停"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = heroContent,
                            )
                            Text(
                                when {
                                    !simAvailable -> "前往「设置」选卡后再开启监听"
                                    !granted -> "首次开启需授予接收短信权限"
                                    !config.monitoring -> "开启后自动归档并按规则通知或转发"
                                    config.accessControlEnabled -> if (config.notifyAdmins) "归档后通知管理员 · 支持私聊查询" else "本地归档 · 管理员推送已关闭"
                                    !config.autoForward -> "仅本地归档 · 群自动汇报已暂停"
                                    !RelayRules.validWebhook(config.webhook) -> "仅本地归档 · 尚未配置群 Webhook"
                                    else -> "按已保存规则转发新短信，断网自动重试"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = heroContent.copy(alpha = 0.82f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Button(
                            enabled = !busy,
                            onClick = { toggle(!config.monitoring) },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            colors = if (activeHealthy) {
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    contentColor = MaterialTheme.colorScheme.primary,
                                )
                            } else {
                                ButtonDefaults.buttonColors()
                            },
                        ) {
                            Text(
                                when {
                                    config.monitoring -> "停止"
                                    simAvailable -> "开启"
                                    else -> "选卡"
                                },
                                maxLines = 1,
                            )
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = heroContent.copy(alpha = 0.16f))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(MaterialTheme.shapes.extraSmall)
                                .clickable(onClick = openSettings)
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Outlined.SimCard, null, Modifier.size(15.dp), tint = heroContent.copy(alpha = 0.8f))
                            Text(
                                simLabel ?: "未选 SIM",
                                style = MaterialTheme.typography.labelMedium,
                                color = heroContent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(MaterialTheme.shapes.extraSmall)
                                .clickable(onClick = openBot)
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Outlined.Hub, null, Modifier.size(15.dp), tint = heroContent.copy(alpha = 0.8f))
                            Text(
                                if (config.accessControlEnabled) bridgeState.substringBefore('；') else channelBadge.first,
                                style = MaterialTheme.typography.labelMedium,
                                color = heroContent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // 2. Unified 3-Column Metrics Strip (Interactive jump to filtered inbox)
            PanelCard(contentPadding = PaddingValues(vertical = 10.dp, horizontal = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MetricCell(
                        label = "已归档",
                        value = stats.total,
                        highlightError = false,
                        modifier = Modifier.weight(1f),
                        onClick = { openInbox("") },
                    )
                    VerticalDivider(
                        modifier = Modifier.height(34.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    MetricCell(
                        label = "已送达",
                        value = stats.sent,
                        highlightError = false,
                        modifier = Modifier.weight(1f),
                        onClick = { openInbox(DeliveryState.SENT) },
                    )
                    VerticalDivider(
                        modifier = Modifier.height(34.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    MetricCell(
                        label = if (stats.failed > 0) "待处理/失败" else "待处理",
                        value = stats.pending + stats.failed,
                        highlightError = stats.failed > 0,
                        modifier = Modifier.weight(1f),
                        onClick = { openInbox(if (stats.failed > 0) DeliveryState.FAILED else DeliveryState.PENDING) },
                    )
                }
            }
        }

        val quickActions: @Composable ColumnScope.() -> Unit = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(onClick = openBot, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.SmartToy, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("配置飞书", maxLines = 1)
                }
                OutlinedButton(onClick = { openInbox("") }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.Sms, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("查看短信", maxLines = 1)
                }
            }
        }

        val checklistCard: @Composable ColumnScope.() -> Unit = {
            PanelCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                PanelHeader("连接与权限检查", Icons.AutoMirrored.Outlined.FactCheck)
                StatusActionRow(
                    label = "监听 SIM",
                    value = if (simAvailable) simLabel.orEmpty() else "待选择",
                    tone = if (simAvailable) BadgeTone.POSITIVE else BadgeTone.WARNING,
                    icon = Icons.Outlined.SimCard,
                    onClick = openSettings,
                )
                CompactDivider()
                StatusActionRow(
                    label = "接收短信权限",
                    value = if (granted) "已授权" else "待授权",
                    tone = if (granted) BadgeTone.POSITIVE else BadgeTone.ERROR,
                    icon = Icons.Outlined.Sms,
                    onClick = openAppSettings,
                )
                CompactDivider()
                StatusActionRow(
                    label = config.connectionMode.label,
                    value = channelBadge.first,
                    tone = channelBadge.second,
                    icon = Icons.Outlined.SmartToy,
                    onClick = openBot,
                )
                CompactDivider()
                if (config.accessControlEnabled) {
                    StatusActionRow(
                        label = "已授权用户",
                        value = if (config.users.isEmpty()) "待添加" else "${config.users.size} 人 · 管理员 $adminCount",
                        tone = if (adminCount > 0) BadgeTone.POSITIVE else BadgeTone.WARNING,
                        icon = Icons.Outlined.AdminPanelSettings,
                        onClick = openAccess,
                    )
                    CompactDivider()
                }
                StatusActionRow(
                    label = "数字脱敏",
                    value = if (config.redactCodes) "已开启" else "已关闭",
                    tone = if (config.redactCodes) BadgeTone.POSITIVE else BadgeTone.NEUTRAL,
                    icon = Icons.Outlined.Password,
                    onClick = openSettings,
                )
            }
        }

        val boundaryNote: @Composable ColumnScope.() -> Unit = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .clickable(onClick = openBoundary)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    Icons.Outlined.Info,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "后台接收依赖系统广播、省电策略与敏感短信限制",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "说明",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        if (wide) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    heroAndMetrics()
                    quickActions()
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    checklistCard()
                    boundaryNote()
                }
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                heroAndMetrics()
                checklistCard()
                quickActions()
                boundaryNote()
            }
        }
    }
}

@Composable
private fun MetricCell(
    label: String,
    value: Int,
    highlightError: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            value.toString(),
            style = MaterialTheme.typography.titleLarge.tabular(),
            fontWeight = FontWeight.Bold,
            color = if (highlightError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Messages(
    records: List<SmsRecord>,
    stats: MessageStats,
    query: String,
    filter: String,
    onQuery: (String) -> Unit,
    onFilter: (String) -> Unit,
    open: (SmsRecord) -> Unit,
    importHistory: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            placeholder = { Text("搜索号码或短信内容", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQuery("") }) {
                        Icon(Icons.Outlined.Close, contentDescription = "清除搜索")
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
        )

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(
                "" to "全部",
                DeliveryState.PENDING to "待发送",
                DeliveryState.SENDING to "发送中",
                DeliveryState.SENT to "已送达",
                DeliveryState.FAILED to if (stats.failed > 0) "失败 (${stats.failed})" else "失败",
                DeliveryState.ARCHIVED to "仅归档",
                DeliveryState.FILTERED to "已过滤",
            ).forEach { (key, label) ->
                FilterChip(
                    selected = filter == key,
                    onClick = { onFilter(key) },
                    label = { Text(label, maxLines = 1) },
                )
            }
        }

        if (records.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    if (query.isNotEmpty() || filter.isNotEmpty()) Icons.Outlined.SearchOff else Icons.Outlined.MarkunreadMailbox,
                    contentDescription = null,
                    modifier = Modifier.size(44.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    if (query.isNotEmpty() || filter.isNotEmpty()) "没有匹配的短信" else "暂无归档短信",
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    if (query.isNotEmpty() || filter.isNotEmpty()) "尝试调整关键词或切换状态筛选" else "开启监听接收新短信，或从右上角导入历史收件箱",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                if (query.isNotEmpty() || filter.isNotEmpty()) {
                    FilledTonalButton(onClick = { onQuery(""); onFilter("") }) { Text("清除筛选") }
                } else {
                    FilledTonalButton(onClick = importHistory) {
                        Icon(Icons.Outlined.Download, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("导入历史短信")
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                items(records, key = { it.id }) { message ->
                    Surface(
                        onClick = { open(message) },
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (!message.isRead) {
                                    Box(
                                        Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                }
                                Text(
                                    message.sender.ifBlank { "未知发送者" },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (message.isRead) FontWeight.Medium else FontWeight.Bold,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                DeliveryBadge(message.status)
                            }
                            Text(
                                message.body,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    "${formatTime(message.receivedAt)} · ${if (message.source == "import") "导入" else "实时"} · 订阅 ${message.subscriptionId}",
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (message.lastError.isNotBlank()) {
                                    Icon(
                                        Icons.Outlined.ErrorOutline,
                                        contentDescription = "包含错误详情",
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Preferences(
    config: RelaySettings,
    busy: Boolean,
    granted: Boolean,
    notifications: Boolean,
    sims: List<ActiveSim>?,
    simListGranted: Boolean,
    simAvailable: Boolean,
    readSims: () -> Unit,
    selectSim: (Int) -> Unit,
    toggle: (Boolean) -> Unit,
    save: (RelaySettings) -> Unit,
    appSettings: () -> Unit,
    battery: () -> Unit,
    importHistory: () -> Unit,
    resume: () -> Unit,
    openBoundary: () -> Unit,
) {
    var subTab by rememberSaveable { mutableIntStateOf(0) }
    var draft by remember(config.copy(monitoring = false, monitoredSubscriptionId = null)) { mutableStateOf(config) }
    val rulesDirty = draft.autoForward != config.autoForward ||
        draft.redactCodes != config.redactCodes ||
        draft.senderRule != config.senderRule ||
        draft.bodyRule != config.bodyRule

    Column(
        modifier = Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SegmentedTabSwitcher(
            labels = listOf("监听与规则", "权限与后台"),
            selectedIndex = subTab,
            onSelect = { subTab = it },
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (subTab == 0) {
                PanelCard {
                    SimPicker(sims, config.monitoredSubscriptionId, simListGranted, busy, readSims, selectSim)
                    CompactDivider()
                    CompactToggleRow(
                        title = "开启短信监听",
                        subtitle = "仅归档并处理所选 SIM 的新短信",
                        checked = config.monitoring,
                        enabled = !busy && (config.monitoring || simAvailable),
                        onCheckedChange = toggle,
                    )
                }

                PanelCard {
                    PanelHeader("转发与过滤规则", Icons.Outlined.Tune)
                    CompactToggleRow(
                        title = "隐藏 4–8 位数字",
                        subtitle = "转发与通知前替换独立数字串，本地保留原文",
                        checked = draft.redactCodes,
                        enabled = !busy,
                        onCheckedChange = { draft = draft.copy(redactCodes = it) },
                    )
                    CompactDivider()
                    CompactToggleRow(
                        title = "群 Webhook 自动汇报",
                        subtitle = if (config.accessControlEnabled) "仅群 Webhook 模式生效，切换后需手动开启" else "新短信按规则自动发送到目标群",
                        checked = draft.autoForward,
                        enabled = !busy,
                        onCheckedChange = { draft = draft.copy(autoForward = it) },
                    )
                    CompactDivider()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Field(
                            label = "发送者过滤",
                            value = draft.senderRule,
                            modifier = Modifier.weight(1f),
                            placeholder = "留空全匹配",
                        ) { draft = draft.copy(senderRule = it.take(200)) }
                        Field(
                            label = "正文过滤",
                            value = draft.bodyRule,
                            modifier = Modifier.weight(1f),
                            placeholder = "留空全匹配",
                        ) { draft = draft.copy(bodyRule = it.take(200)) }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            "均填写时需同时满足；对新入库短信生效。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            enabled = !busy,
                            onClick = {
                                save(
                                    config.copy(
                                        autoForward = draft.autoForward,
                                        redactCodes = draft.redactCodes,
                                        senderRule = draft.senderRule,
                                        bodyRule = draft.bodyRule,
                                    )
                                )
                            },
                        ) {
                            Text(if (rulesDirty) "保存修改" else "保存规则")
                        }
                    }
                }
            } else {
                PanelCard {
                    PanelHeader("系统权限与后台保活", Icons.Outlined.Shield)
                    StatusActionRow(
                        label = "接收短信权限",
                        value = if (granted) "已授权" else "未授权",
                        tone = if (granted) BadgeTone.POSITIVE else BadgeTone.ERROR,
                        icon = Icons.Outlined.Sms,
                        onClick = appSettings,
                    )
                    CompactDivider()
                    StatusActionRow(
                        label = "通知权限",
                        value = if (notifications) "已授权" else "未授权",
                        tone = if (notifications) BadgeTone.POSITIVE else BadgeTone.WARNING,
                        icon = Icons.Outlined.Notifications,
                        onClick = appSettings,
                    )
                    CompactDivider()
                    StatusActionRow(
                        label = "运行环境",
                        value = "Android ${Build.VERSION.RELEASE} / API ${Build.VERSION.SDK_INT}",
                        tone = BadgeTone.NEUTRAL,
                        icon = Icons.Outlined.PhoneAndroid,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = appSettings, modifier = Modifier.weight(1f)) {
                            Text("应用权限", maxLines = 1)
                        }
                        OutlinedButton(onClick = battery, modifier = Modifier.weight(1f)) {
                            Text("电池优化", maxLines = 1)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (config.monitoring) {
                            FilledTonalButton(
                                enabled = !busy && simAvailable,
                                onClick = { toggle(true) },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("恢复常驻通知", maxLines = 1)
                            }
                        }
                        OutlinedButton(
                            onClick = resume,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("检查待发队列", maxLines = 1)
                        }
                    }
                }

                PanelCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("本地短信数据", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "本地保留原文副本；删除只影响本应用，不改系统收件箱。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        FilledTonalButton(enabled = !busy, onClick = importHistory) {
                            Text("导入历史")
                        }
                    }
                }

                if (Build.VERSION.SDK_INT >= 37) {
                    InlineBanner(
                        text = "Android 17 对部分验证码短信增加最多三小时广播延迟。",
                        tone = BadgeTone.ERROR,
                        icon = Icons.Outlined.WarningAmber,
                    )
                }

                Surface(
                    onClick = openBoundary,
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "短信桥 v${BuildConfig.VERSION_NAME} · 运行边界与兼容性说明",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            Icons.Outlined.ChevronRight,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun MessageDetailSheet(
    record: SmsRecord,
    busy: Boolean,
    allowGroupForward: Boolean,
    dismiss: () -> Unit,
    delete: () -> Unit,
    retry: () -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmSend by remember { mutableStateOf(false) }
    var showPayload by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    record.sender.ifBlank { "短信详情" },
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                DeliveryBadge(record.status)
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StatusPill(formatTime(record.receivedAt), BadgeTone.NEUTRAL, icon = Icons.Outlined.Schedule)
                StatusPill("订阅 ${record.subscriptionId}", BadgeTone.NEUTRAL, icon = Icons.Outlined.SimCard)
                StatusPill("尝试 ${record.attempts} 次", BadgeTone.NEUTRAL)
                StatusPill("ID ${record.id.take(12)}", BadgeTone.NEUTRAL)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SelectionContainer {
                        Text(
                            record.body,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }

                if (record.lastError.isNotBlank()) {
                    InlineBanner(
                        text = record.lastError,
                        tone = BadgeTone.ERROR,
                        icon = Icons.Outlined.ErrorOutline,
                    )
                }

                if (record.payload.isNotBlank()) {
                    Surface(
                        onClick = { showPayload = !showPayload },
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "转发内容预览",
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    if (showPayload) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            if (showPayload) {
                                SelectionContainer {
                                    Text(
                                        record.payload,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                if (!allowGroupForward) {
                    Text(
                        "权限模式下，请在机器人私聊发送 /retry ${record.id.take(12)}，系统将重新核对权限。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            CompactDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    enabled = !busy && record.status != DeliveryState.SENDING,
                    onClick = { confirmDelete = true },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Icon(Icons.Outlined.DeleteOutline, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("删除副本", maxLines = 1)
                }
                if (allowGroupForward) {
                    val canRetry = !busy && record.status !in setOf(
                        DeliveryState.SENDING, DeliveryState.SENT, DeliveryState.PENDING
                    )
                    Button(
                        enabled = canRetry,
                        onClick = { confirmSend = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Send, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("发送 / 重试", maxLines = 1)
                    }
                } else {
                    FilledTonalButton(onClick = dismiss, modifier = Modifier.weight(1f)) {
                        Text("关闭")
                    }
                }
            }
        }
    }

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("删除这条记录？") },
        text = { Text("只删除本应用的短信副本，已发送的群消息和系统短信不受影响。") },
        confirmButton = { TextButton(onClick = delete) { Text("删除", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
    )

    if (confirmSend) AlertDialog(
        onDismissRequest = { confirmSend = false },
        title = { Text("发送到当前机器人所在群？") },
        text = { Text("将按当前保存的机器人与脱敏配置发送这条短信。手动发送会忽略发送者与正文过滤条件；群成员可看到转发内容。") },
        confirmButton = { TextButton(onClick = retry) { Text("确认发送") } },
        dismissButton = { TextButton(onClick = { confirmSend = false }) { Text("取消") } },
    )
}

private fun formatTime(time: Long): String = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")
    .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(time))
