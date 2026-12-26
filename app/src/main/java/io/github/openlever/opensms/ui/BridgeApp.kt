package io.github.openlever.opensms.ui

import android.os.Build
import androidx.annotation.StringRes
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.openlever.opensms.BuildConfig
import io.github.openlever.opensms.R
import io.github.openlever.opensms.core.BotLanguage
import io.github.openlever.opensms.core.ConnectionMode
import io.github.openlever.opensms.core.ConnectionPolicy
import io.github.openlever.opensms.core.RelayRules
import io.github.openlever.opensms.data.*
import io.github.openlever.opensms.notify.NoticePolicy
import io.github.openlever.opensms.sms.ActiveSim
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val TAB_OVERVIEW = 0
private const val TAB_MESSAGES = 1
private const val TAB_CONNECTIONS = 2
private const val TAB_ACCESS = 3
private const val TAB_SETTINGS = 4

private data class Destination(
    @StringRes val titleRes: Int,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
)

private val destinations = listOf(
    Destination(R.string.nav_overview, Icons.Outlined.Dashboard, Icons.Filled.Dashboard),
    Destination(R.string.nav_inbox, Icons.Outlined.Sms, Icons.Filled.Sms),
    Destination(R.string.nav_bot, Icons.Outlined.SmartToy, Icons.Filled.SmartToy),
    Destination(R.string.nav_access, Icons.Outlined.AdminPanelSettings, Icons.Filled.AdminPanelSettings),
    Destination(R.string.nav_settings, Icons.Outlined.Settings, Icons.Filled.Settings),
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
    currentLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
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
    val simLabel = sims?.firstOrNull { it.subscriptionId == simId }?.label
        ?: simId?.let { stringResource(R.string.sim_sub_id_format, it) }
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
                            label = {
                                Text(stringResource(item.titleRes), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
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
                                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
                                    StatusPill(
                                        text = stringResource(
                                            if (config.connectionMode == ConnectionMode.APP_LONG_CONNECTION) R.string.mode_pill_long_conn
                                            else R.string.mode_pill_webhook
                                        ),
                                        tone = BadgeTone.PRIMARY,
                                    )
                                }
                                TAB_MESSAGES -> Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(stringResource(R.string.title_inbox), style = MaterialTheme.typography.titleLarge)
                                    StatusPill(
                                        text = stringResource(R.string.inbox_count_pill, stats.total),
                                        tone = BadgeTone.NEUTRAL,
                                    )
                                }
                                TAB_CONNECTIONS -> Text(
                                    stringResource(R.string.title_connections),
                                    style = MaterialTheme.typography.titleLarge,
                                )
                                TAB_ACCESS -> Text(
                                    stringResource(R.string.title_access),
                                    style = MaterialTheme.typography.titleLarge,
                                )
                                else -> Text(
                                    stringResource(R.string.title_settings),
                                    style = MaterialTheme.typography.titleLarge,
                                )
                            }
                        },
                        actions = {
                            when (selected) {
                                TAB_OVERVIEW -> IconButton(onClick = { showBoundarySheet = true }) {
                                    Icon(Icons.Outlined.Info, contentDescription = stringResource(R.string.cd_runtime_info))
                                }
                                TAB_MESSAGES -> TextButton(
                                    enabled = !busy,
                                    onClick = { importConfirm = true },
                                    modifier = Modifier.padding(end = 4.dp),
                                ) {
                                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.action_import))
                                }
                                TAB_CONNECTIONS -> TextButton(
                                    onClick = { showBotGuideSheet = true },
                                    modifier = Modifier.padding(end = 4.dp),
                                ) {
                                    Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.action_guide))
                                }
                                TAB_ACCESS -> TextButton(
                                    onClick = { showCommandSheet = true },
                                    modifier = Modifier.padding(end = 4.dp),
                                ) {
                                    Icon(Icons.Outlined.Terminal, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.action_commands))
                                }
                                TAB_SETTINGS -> IconButton(onClick = { showBoundarySheet = true }) {
                                    Icon(Icons.Outlined.Info, contentDescription = stringResource(R.string.cd_runtime_version))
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
                                    label = {
                                        Text(stringResource(item.titleRes), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    },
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
                            Notice(stringResource(R.string.banner_storage_error), true)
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
                                currentLanguage = currentLanguage,
                                onSelectLanguage = onSelectLanguage,
                                onSelectBotLanguage = model::setBotLanguage,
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
        InfoBottomSheet(title = stringResource(R.string.sheet_boundary_title), onDismiss = { showBoundarySheet = false }) {
            if (Build.VERSION.SDK_INT >= 37) {
                InlineBanner(
                    text = stringResource(R.string.banner_android17_delay_full),
                    tone = BadgeTone.ERROR,
                    icon = Icons.Outlined.WarningAmber,
                )
            }
            PanelCard {
                PanelHeader(stringResource(R.string.boundary_background_title), Icons.Outlined.Shield)
                Text(
                    stringResource(R.string.boundary_background_body_1),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.boundary_background_body_2),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            PanelCard {
                PanelHeader(stringResource(R.string.boundary_privacy_title), Icons.Outlined.Lock)
                Text(
                    stringResource(R.string.boundary_privacy_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                stringResource(R.string.boundary_version_footer, BuildConfig.VERSION_NAME, Build.VERSION.RELEASE, Build.VERSION.SDK_INT),
                style = MaterialTheme.typography.labelMedium.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp),
            )
        }
    }

    if (consent) AlertDialog(
        onDismissRequest = { consent = false },
        icon = { Icon(Icons.Outlined.PrivacyTip, null) },
        title = { Text(stringResource(R.string.dialog_consent_title)) },
        text = {
            val label = simLabel.orEmpty()
            val body = when {
                config.accessControlEnabled && config.notifyAdmins ->
                    stringResource(R.string.dialog_consent_access_notify, label)
                config.accessControlEnabled ->
                    stringResource(R.string.dialog_consent_access_silent, label)
                config.autoForward && RelayRules.validWebhook(config.webhook) ->
                    stringResource(
                        R.string.dialog_consent_webhook_active,
                        label,
                        stringResource(if (config.redactCodes) R.string.state_enabled_inline else R.string.state_disabled_inline),
                    )
                else -> stringResource(R.string.dialog_consent_webhook_local, label)
            }
            Text(body)
        },
        confirmButton = {
            TextButton(enabled = !busy && simAvailable, onClick = { consent = false; onEnable() }) {
                Text(stringResource(R.string.action_agree_enable))
            }
        },
        dismissButton = {
            TextButton(onClick = { consent = false }) { Text(stringResource(R.string.action_cancel)) }
        },
    )

    if (importConfirm) AlertDialog(
        onDismissRequest = { importConfirm = false },
        icon = { Icon(Icons.Outlined.Download, null) },
        title = { Text(stringResource(R.string.dialog_import_title)) },
        text = { Text(stringResource(R.string.dialog_import_text)) },
        confirmButton = {
            TextButton(enabled = !busy, onClick = { importConfirm = false; onImport() }) {
                Text(stringResource(R.string.action_grant_import))
            }
        },
        dismissButton = {
            TextButton(onClick = { importConfirm = false }) { Text(stringResource(R.string.action_cancel)) }
        },
    )

    if (permissionMessage.isNotEmpty()) AlertDialog(
        onDismissRequest = dismissPermissionMessage,
        icon = { Icon(Icons.Outlined.AdminPanelSettings, null) },
        title = { Text(stringResource(R.string.dialog_permission_title)) },
        text = { Text(permissionMessage) },
        confirmButton = {
            TextButton(onClick = { dismissPermissionMessage(); onAppSettings() }) {
                Text(stringResource(R.string.action_app_settings))
            }
        },
        dismissButton = {
            TextButton(onClick = dismissPermissionMessage) { Text(stringResource(R.string.action_got_it)) }
        },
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
        !configured -> stringResource(R.string.status_needs_setup) to BadgeTone.WARNING
        config.accessControlEnabled && config.bridgeEnabled -> stringResource(R.string.status_link_active) to BadgeTone.POSITIVE
        config.accessControlEnabled -> stringResource(R.string.status_configured_idle) to BadgeTone.NEUTRAL
        config.autoForward -> stringResource(R.string.status_autoforward_on) to BadgeTone.POSITIVE
        else -> stringResource(R.string.status_autoforward_paused) to BadgeTone.WARNING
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
                                stringResource(
                                    when {
                                        config.monitoring && !simAvailable -> R.string.hero_sim_unavailable
                                        config.monitoring && granted -> R.string.hero_monitoring_on
                                        config.monitoring -> R.string.hero_need_sms_perm
                                        !simAvailable -> R.string.hero_select_sim
                                        else -> R.string.hero_monitoring_paused
                                    }
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = heroContent,
                            )
                            Text(
                                stringResource(
                                    when {
                                        !simAvailable -> R.string.hero_sub_select_sim
                                        !granted -> R.string.hero_sub_need_perm
                                        !config.monitoring -> R.string.hero_sub_paused
                                        config.accessControlEnabled -> if (config.notifyAdmins) R.string.hero_sub_access_notify else R.string.hero_sub_access_local
                                        !config.autoForward -> R.string.hero_sub_webhook_paused
                                        !RelayRules.validWebhook(config.webhook) -> R.string.hero_sub_webhook_missing
                                        else -> R.string.hero_sub_webhook_active
                                    }
                                ),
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
                                stringResource(
                                    when {
                                        config.monitoring -> R.string.action_stop
                                        simAvailable -> R.string.action_start
                                        else -> R.string.action_pick_sim
                                    }
                                ),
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
                                simLabel ?: stringResource(R.string.overview_no_sim),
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
                                if (config.accessControlEnabled) localizeBridgeStateShort(bridgeState) else channelBadge.first,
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
                        label = stringResource(R.string.metric_archived),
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
                        label = stringResource(R.string.metric_sent),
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
                        label = stringResource(if (stats.failed > 0) R.string.metric_pending_failed else R.string.metric_pending),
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
                FilledTonalButton(
                    onClick = openBot,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Outlined.SmartToy, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_setup_bot), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = { openInbox("") },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Outlined.Sms, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_view_inbox), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        val checklistCard: @Composable ColumnScope.() -> Unit = {
            PanelCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                PanelHeader(stringResource(R.string.overview_checklist_title), Icons.AutoMirrored.Outlined.FactCheck)
                StatusActionRow(
                    label = stringResource(R.string.label_monitored_sim),
                    value = if (simAvailable) simLabel.orEmpty() else stringResource(R.string.status_unselected),
                    tone = if (simAvailable) BadgeTone.POSITIVE else BadgeTone.WARNING,
                    icon = Icons.Outlined.SimCard,
                    onClick = openSettings,
                )
                CompactDivider()
                StatusActionRow(
                    label = stringResource(R.string.label_sms_permission),
                    value = stringResource(if (granted) R.string.status_granted else R.string.status_missing),
                    tone = if (granted) BadgeTone.POSITIVE else BadgeTone.ERROR,
                    icon = Icons.Outlined.Sms,
                    onClick = openAppSettings,
                )
                CompactDivider()
                StatusActionRow(
                    label = config.connectionMode.localizedLabel(),
                    value = channelBadge.first,
                    tone = channelBadge.second,
                    icon = Icons.Outlined.SmartToy,
                    onClick = openBot,
                )
                CompactDivider()
                if (config.accessControlEnabled) {
                    StatusActionRow(
                        label = stringResource(R.string.label_authorized_users),
                        value = if (config.users.isEmpty()) stringResource(R.string.status_none_added)
                        else stringResource(R.string.overview_users_summary, config.users.size, adminCount),
                        tone = if (adminCount > 0) BadgeTone.POSITIVE else BadgeTone.WARNING,
                        icon = Icons.Outlined.AdminPanelSettings,
                        onClick = openAccess,
                    )
                    CompactDivider()
                }
                StatusActionRow(
                    label = stringResource(R.string.label_digit_masking),
                    value = stringResource(if (config.redactCodes) R.string.status_on else R.string.status_off),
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
                    stringResource(R.string.overview_boundary_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    stringResource(R.string.action_details),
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
            placeholder = {
                Text(stringResource(R.string.inbox_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQuery("") }) {
                        Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.cd_clear_search))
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
                "" to stringResource(R.string.filter_all),
                DeliveryState.PENDING to stringResource(R.string.delivery_pending),
                DeliveryState.SENDING to stringResource(R.string.delivery_sending),
                DeliveryState.SENT to stringResource(R.string.delivery_sent),
                DeliveryState.FAILED to if (stats.failed > 0) stringResource(R.string.filter_failed_count, stats.failed)
                else stringResource(R.string.filter_failed),
                DeliveryState.ARCHIVED to stringResource(R.string.delivery_archived),
                DeliveryState.FILTERED to stringResource(R.string.delivery_filtered),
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
                    stringResource(
                        if (query.isNotEmpty() || filter.isNotEmpty()) R.string.inbox_empty_filtered_title
                        else R.string.inbox_empty_title
                    ),
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(
                        if (query.isNotEmpty() || filter.isNotEmpty()) R.string.inbox_empty_filtered_sub
                        else R.string.inbox_empty_sub
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                if (query.isNotEmpty() || filter.isNotEmpty()) {
                    FilledTonalButton(onClick = { onQuery(""); onFilter("") }) {
                        Text(stringResource(R.string.action_clear_filters))
                    }
                } else {
                    FilledTonalButton(onClick = importHistory) {
                        Icon(Icons.Outlined.Download, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_import_history))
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
                                    message.sender.ifBlank { stringResource(R.string.sender_unknown) },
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
                                val sourceLabel = stringResource(
                                    if (message.source == "import") R.string.source_import else R.string.source_live
                                )
                                Text(
                                    stringResource(
                                        R.string.inbox_meta_row,
                                        formatTime(message.receivedAt),
                                        sourceLabel,
                                        message.subscriptionId,
                                    ),
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (message.lastError.isNotBlank()) {
                                    Icon(
                                        Icons.Outlined.ErrorOutline,
                                        contentDescription = stringResource(R.string.cd_has_error),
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
    currentLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectBotLanguage: (BotLanguage) -> Unit,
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
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SegmentedTabSwitcher(
            labels = listOf(
                stringResource(R.string.settings_tab_rules),
                stringResource(R.string.settings_tab_system),
            ),
            selectedIndex = subTab,
            onSelect = { subTab = it },
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (subTab == 0) {
                PanelCard {
                    SimPicker(sims, config.monitoredSubscriptionId, simListGranted, busy, readSims, selectSim)
                    CompactDivider()
                    CompactToggleRow(
                        title = stringResource(R.string.settings_monitoring_title),
                        subtitle = stringResource(R.string.settings_monitoring_sub),
                        checked = config.monitoring,
                        enabled = !busy && (config.monitoring || simAvailable),
                        onCheckedChange = toggle,
                    )
                }

                PanelCard {
                    PanelHeader(stringResource(R.string.settings_rules_title), Icons.Outlined.Tune)
                    CompactToggleRow(
                        title = stringResource(R.string.settings_redact_title),
                        subtitle = stringResource(R.string.settings_redact_sub),
                        checked = draft.redactCodes,
                        enabled = !busy,
                        onCheckedChange = { draft = draft.copy(redactCodes = it) },
                    )
                    CompactDivider()
                    CompactToggleRow(
                        title = stringResource(R.string.settings_autoforward_title),
                        subtitle = stringResource(
                            if (config.accessControlEnabled) R.string.settings_autoforward_sub_access
                            else R.string.settings_autoforward_sub_webhook
                        ),
                        checked = draft.autoForward,
                        enabled = !busy,
                        onCheckedChange = { draft = draft.copy(autoForward = it) },
                    )
                    CompactDivider()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Field(
                            label = stringResource(R.string.field_sender_filter),
                            value = draft.senderRule,
                            modifier = Modifier.weight(1f),
                            placeholder = stringResource(R.string.placeholder_match_all),
                        ) { draft = draft.copy(senderRule = it.take(200)) }
                        Field(
                            label = stringResource(R.string.field_body_filter),
                            value = draft.bodyRule,
                            modifier = Modifier.weight(1f),
                            placeholder = stringResource(R.string.placeholder_match_all),
                        ) { draft = draft.copy(bodyRule = it.take(200)) }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            stringResource(R.string.settings_filter_hint),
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
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                stringResource(if (rulesDirty) R.string.action_save_changes else R.string.action_save_rules),
                                maxLines = 1,
                            )
                        }
                    }
                }

                PanelCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                    PanelHeader(stringResource(R.string.settings_bot_language_title), Icons.Outlined.Translate)
                    Text(
                        stringResource(R.string.settings_bot_language_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SegmentedTabSwitcher(
                        labels = listOf(
                            stringResource(R.string.language_zh),
                            stringResource(R.string.language_en),
                        ),
                        selectedIndex = BotLanguage.entries.indexOf(config.botLanguage),
                        enabled = !busy,
                        onSelect = { index -> onSelectBotLanguage(BotLanguage.entries[index]) },
                    )
                }
            } else {
                PanelCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                    PanelHeader(stringResource(R.string.settings_system_title), Icons.Outlined.Shield)
                    StatusActionRow(
                        label = stringResource(R.string.label_sms_permission),
                        value = stringResource(if (granted) R.string.status_granted else R.string.status_not_granted),
                        tone = if (granted) BadgeTone.POSITIVE else BadgeTone.ERROR,
                        icon = Icons.Outlined.Sms,
                        onClick = appSettings,
                    )
                    CompactDivider()
                    StatusActionRow(
                        label = stringResource(R.string.label_notification_permission),
                        value = stringResource(if (notifications) R.string.status_granted else R.string.status_not_granted),
                        tone = if (notifications) BadgeTone.POSITIVE else BadgeTone.WARNING,
                        icon = Icons.Outlined.Notifications,
                        onClick = appSettings,
                    )
                    CompactDivider()
                    StatusActionRow(
                        label = stringResource(R.string.label_environment),
                        value = stringResource(R.string.env_android_api, Build.VERSION.RELEASE, Build.VERSION.SDK_INT),
                        tone = BadgeTone.NEUTRAL,
                        icon = Icons.Outlined.PhoneAndroid,
                    )
                    CompactDivider()
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                Icons.Outlined.Language,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                stringResource(R.string.settings_language),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        SegmentedTabSwitcher(
                            labels = listOf(
                                stringResource(R.string.language_system),
                                stringResource(R.string.language_zh),
                                stringResource(R.string.language_en),
                            ),
                            selectedIndex = AppLanguage.entries.indexOf(currentLanguage),
                            onSelect = { index -> onSelectLanguage(AppLanguage.entries[index]) },
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = appSettings,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.action_permissions), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = battery,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.action_battery), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (config.monitoring) {
                            FilledTonalButton(
                                enabled = !busy && simAvailable,
                                onClick = { toggle(true) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(stringResource(R.string.action_restore_notif), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        OutlinedButton(
                            onClick = resume,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.action_check_queue), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                PanelCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(R.string.settings_local_data_title), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(R.string.settings_local_data_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        FilledTonalButton(
                            enabled = !busy,
                            onClick = importHistory,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(stringResource(R.string.action_import_short), maxLines = 1)
                        }
                    }
                }

                if (Build.VERSION.SDK_INT >= 37) {
                    InlineBanner(
                        text = stringResource(R.string.banner_android17_delay_short),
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
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.settings_boundary_footer, BuildConfig.VERSION_NAME),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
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
    val context = LocalContext.current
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
                    record.sender.ifBlank { stringResource(R.string.detail_title_fallback) },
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
                StatusPill(stringResource(R.string.pill_sub_id, record.subscriptionId), BadgeTone.NEUTRAL, icon = Icons.Outlined.SimCard)
                StatusPill(stringResource(R.string.pill_attempts, record.attempts), BadgeTone.NEUTRAL)
                StatusPill(stringResource(R.string.pill_msg_id, record.id.take(12)), BadgeTone.NEUTRAL)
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
                        text = localizeBackendMessage(context, record.lastError),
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
                                    stringResource(R.string.detail_payload_preview),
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
                        stringResource(R.string.detail_access_retry_hint, record.id.take(12)),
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
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Icon(Icons.Outlined.DeleteOutline, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.action_delete_copy), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (allowGroupForward) {
                    val canRetry = !busy && record.status !in setOf(
                        DeliveryState.SENDING, DeliveryState.SENT, DeliveryState.PENDING
                    )
                    Button(
                        enabled = canRetry,
                        onClick = { confirmSend = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Send, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_send_retry), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    FilledTonalButton(onClick = dismiss, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.action_close), maxLines = 1)
                    }
                }
            }
        }
    }

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(stringResource(R.string.dialog_delete_title)) },
        text = { Text(stringResource(R.string.dialog_delete_text)) },
        confirmButton = {
            TextButton(onClick = delete) {
                Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) }
        },
    )

    if (confirmSend) AlertDialog(
        onDismissRequest = { confirmSend = false },
        title = { Text(stringResource(R.string.dialog_send_title)) },
        text = { Text(stringResource(R.string.dialog_send_text)) },
        confirmButton = {
            TextButton(onClick = retry) { Text(stringResource(R.string.action_confirm_send)) }
        },
        dismissButton = {
            TextButton(onClick = { confirmSend = false }) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

private fun formatTime(time: Long): String = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")
    .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(time))
