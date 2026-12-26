package io.github.openlever.opensms.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.openlever.opensms.R
import io.github.openlever.opensms.core.ConnectionMode
import io.github.openlever.opensms.core.FeishuRegion
import io.github.openlever.opensms.core.RelayRules
import io.github.openlever.opensms.data.RelaySettings

@Composable
fun ConnectionsScreen(
    model: BridgeViewModel,
    manageUsers: () -> Unit,
    openSettings: () -> Unit,
    showGuide: Boolean,
    onDismissGuide: () -> Unit,
) {
    val config by model.settings.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    var pending by remember { mutableStateOf<ConnectionMode?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SegmentedTabSwitcher(
            labels = listOf(
                stringResource(R.string.mode_tab_long_conn),
                stringResource(R.string.mode_tab_webhook),
            ),
            selectedIndex = ConnectionMode.entries.indexOf(config.connectionMode),
            enabled = !busy,
            onSelect = { index ->
                val target = ConnectionMode.entries[index]
                if (target != config.connectionMode) pending = target
            },
        )

        Text(
            stringResource(
                if (config.connectionMode == ConnectionMode.APP_LONG_CONNECTION) R.string.conn_sub_long_conn
                else R.string.conn_sub_webhook
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (config.connectionMode) {
                ConnectionMode.APP_LONG_CONNECTION -> {
                    AppConnectionPanel(model = model, manageUsers = manageUsers)
                }
                ConnectionMode.GROUP_WEBHOOK -> {
                    WebhookConnectionContent(
                        config = config,
                        busy = busy,
                        save = model::save,
                        test = model::testConnection,
                        openSettings = openSettings,
                    )
                }
            }
        }
    }

    if (showGuide) {
        InfoBottomSheet(title = stringResource(R.string.sheet_guide_title), onDismiss = onDismissGuide) {
            PanelCard {
                PanelHeader(stringResource(R.string.guide_long_conn_title), Icons.Outlined.Hub)
                Text(
                    stringResource(R.string.guide_long_conn_steps),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.guide_long_conn_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            PanelCard {
                PanelHeader(stringResource(R.string.guide_webhook_title), Icons.Outlined.SmartToy)
                Text(
                    stringResource(R.string.guide_webhook_body_1),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.guide_webhook_body_2),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    pending?.let { mode ->
        AlertDialog(
            onDismissRequest = { if (!busy) pending = null },
            icon = { Icon(Icons.Outlined.SwapHoriz, null) },
            title = { Text(stringResource(R.string.dialog_switch_mode_title, mode.localizedLabel())) },
            text = {
                Text(
                    stringResource(
                        if (mode == ConnectionMode.GROUP_WEBHOOK) R.string.dialog_switch_to_webhook
                        else R.string.dialog_switch_to_long_conn
                    )
                )
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = { model.setConnectionMode(mode); pending = null }) {
                    Text(stringResource(R.string.action_confirm_switch))
                }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { pending = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
internal fun AppConnectionPanel(model: BridgeViewModel, manageUsers: () -> Unit) {
    val config by model.settings.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val state by model.bridgeState.collectAsStateWithLifecycle()
    var draft by remember(config.botAppSecret, config.bridgeAppId, config.bridgeTenant, config.bridgeRegion) { mutableStateOf(config) }
    var secretVisible by remember { mutableStateOf(false) }
    val dirty = draft.bridgeRegion != config.bridgeRegion ||
        draft.bridgeAppId != config.bridgeAppId ||
        draft.botAppSecret != config.botAppSecret ||
        draft.bridgeTenant != config.bridgeTenant

    // 1. Live service status & direct controls right at top
    PanelCard(
        containerColor = if (config.bridgeEnabled) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        PanelHeader(
            title = stringResource(R.string.conn_service_title),
            icon = if (config.bridgeEnabled) Icons.Outlined.Sensors else Icons.Outlined.CloudOff,
            trailing = {
                StatusPill(
                    text = stringResource(if (config.bridgeEnabled) R.string.status_running else R.string.status_stopped),
                    tone = if (config.bridgeEnabled) BadgeTone.POSITIVE else BadgeTone.NEUTRAL,
                )
            },
        )
        Text(
            localizeBridgeState(state),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(
                enabled = !busy && config.accessControlEnabled,
                onClick = { model.setBridgeEnabled(true) },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    if (config.bridgeEnabled) Icons.Outlined.Refresh else Icons.Outlined.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    stringResource(if (config.bridgeEnabled) R.string.action_reconnect else R.string.action_connect),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (config.bridgeEnabled) {
                OutlinedButton(
                    enabled = !busy,
                    onClick = { model.setBridgeEnabled(false) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Outlined.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(R.string.action_stop_service),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    // 2. Compact credentials card (region switcher, secret toggle, side-by-side save/test)
    PanelCard {
        PanelHeader(stringResource(R.string.conn_creds_title), Icons.Outlined.Key)
        SegmentedTabSwitcher(
            labels = listOf(
                stringResource(R.string.region_feishu_cn),
                stringResource(R.string.region_lark_global),
            ),
            selectedIndex = FeishuRegion.entries.indexOf(draft.bridgeRegion),
            enabled = !busy,
            onSelect = { index -> draft = draft.copy(bridgeRegion = FeishuRegion.entries[index]) },
        )
        Field(
            label = stringResource(R.string.field_app_id),
            value = draft.bridgeAppId,
            placeholder = stringResource(R.string.placeholder_app_id),
        ) { draft = draft.copy(bridgeAppId = it.trim()) }
        SecretField(
            label = stringResource(R.string.field_app_secret),
            value = draft.botAppSecret,
            visible = secretVisible,
            onToggleVisible = { secretVisible = !secretVisible },
        ) { draft = draft.copy(botAppSecret = it.trim()) }
        Field(
            label = stringResource(R.string.field_tenant_key),
            value = draft.bridgeTenant,
            placeholder = stringResource(R.string.placeholder_tenant_key),
        ) { draft = draft.copy(bridgeTenant = it.trim()) }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                enabled = !busy,
                onClick = { model.saveBridge(draft) },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    stringResource(if (dirty) R.string.action_save_changes else R.string.action_save_config),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            OutlinedButton(
                enabled = !busy,
                onClick = model::testBridge,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    stringResource(R.string.action_test_creds),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            stringResource(R.string.conn_creds_hint),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    // 3. Direct jump row to Access tab
    Surface(
        onClick = manageUsers,
        enabled = !busy,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Outlined.AdminPanelSettings, null, tint = MaterialTheme.colorScheme.primary)
            Text(
                stringResource(R.string.conn_manage_users),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            StatusPill(stringResource(R.string.pill_user_count, config.users.size), BadgeTone.PRIMARY)
            Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun WebhookConnectionContent(
    config: RelaySettings,
    busy: Boolean,
    save: (RelaySettings) -> Unit,
    test: () -> Unit,
    openSettings: () -> Unit,
) {
    var draft by remember(config.webhook, config.secret, config.prefix, config.deviceLabel) { mutableStateOf(config) }
    var visible by remember { mutableStateOf(false) }
    val valid = draft.webhook.isBlank() || RelayRules.validWebhook(draft.webhook)
    val dirty = draft.webhook != config.webhook ||
        draft.secret != config.secret ||
        draft.prefix != config.prefix ||
        draft.deviceLabel != config.deviceLabel

    if (!config.autoForward) {
        InlineBanner(
            text = stringResource(R.string.webhook_paused_banner),
            tone = BadgeTone.WARNING,
            icon = Icons.Outlined.PauseCircle,
            actionLabel = stringResource(R.string.action_go_settings),
            onAction = openSettings,
        )
    }

    PanelCard {
        PanelHeader(stringResource(R.string.webhook_card_title), Icons.Outlined.SmartToy)
        SecretField(
            label = stringResource(R.string.field_webhook_url),
            value = draft.webhook,
            visible = visible,
            onToggleVisible = { visible = !visible },
            isError = !valid,
            supportingText = if (valid) null else stringResource(R.string.err_webhook_https_only),
        ) { draft = draft.copy(webhook = it.trim()) }
        SecretField(
            label = stringResource(R.string.field_signing_secret),
            value = draft.secret,
            visible = visible,
            onToggleVisible = { visible = !visible },
        ) { draft = draft.copy(secret = it.trim()) }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field(
                label = stringResource(R.string.field_prefix),
                value = draft.prefix,
                modifier = Modifier.weight(1f),
            ) { draft = draft.copy(prefix = it.take(100)) }
            Field(
                label = stringResource(R.string.field_device_label),
                value = draft.deviceLabel,
                modifier = Modifier.weight(1f),
            ) { draft = draft.copy(deviceLabel = it.take(100)) }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                enabled = !busy && valid,
                onClick = {
                    save(
                        config.copy(
                            webhook = draft.webhook,
                            secret = draft.secret,
                            prefix = draft.prefix,
                            deviceLabel = draft.deviceLabel,
                        )
                    )
                },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    stringResource(if (dirty) R.string.action_save_changes else R.string.action_save_config),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            OutlinedButton(
                enabled = !busy && !dirty && RelayRules.validWebhook(config.webhook),
                onClick = test,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.AutoMirrored.Outlined.Send, null, Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    stringResource(R.string.action_test_connection),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            stringResource(if (dirty) R.string.webhook_dirty_hint else R.string.webhook_saved_hint),
            style = MaterialTheme.typography.labelSmall,
            color = if (dirty) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
