package io.github.smsbridge.ui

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.smsbridge.core.ConnectionMode
import io.github.smsbridge.core.RelayRules
import io.github.smsbridge.data.RelaySettings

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
            labels = listOf("应用长连接", "群 Webhook"),
            selectedIndex = ConnectionMode.entries.indexOf(config.connectionMode),
            enabled = !busy,
            onSelect = { index ->
                val target = ConnectionMode.entries[index]
                if (target != config.connectionMode) pending = target
            },
        )

        Text(
            if (config.connectionMode == ConnectionMode.APP_LONG_CONNECTION) {
                "支持私聊指令、角色权限、管理员通知与通讯录选人"
            } else {
                "单向群汇报、签名校验与失败重试（无个人权限）"
            },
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
        InfoBottomSheet(title = "飞书配置指南", onDismiss = onDismissGuide) {
            PanelCard {
                PanelHeader("应用机器人长连接（推荐）", Icons.Outlined.Hub)
                Text(
                    "1. 在飞书开放平台创建企业自建应用并开启机器人能力。\n" +
                        "2. 申请权限：im:message.p2p_msg:readonly、im:message:send_as_bot。\n" +
                        "3. 在本页保存 App ID 与 App Secret 并开启直连，再于飞书后台配置「使用长连接接收事件」订阅 im.message.receive_v1 并发布。\n" +
                        "4. 私聊机器人发送 /whoami，将返回的 tenant_key 填回保存，最后在「权限」页添加用户与角色并恢复连接。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "注：tenant_key 留空时仅开放 /whoami 与 /help；更换应用或租户会自动清空旧授权。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            PanelCard {
                PanelHeader("群自定义机器人 Webhook", Icons.Outlined.SmartToy)
                Text(
                    "在目标飞书群添加「自定义机器人」，复制 Webhook 地址并粘贴。如群机器人启用了安全关键词或签名校验，请对应填写消息前缀与签名密钥。切换至群 Webhook 后自动汇报默认暂停，需确认目标群后在「设置」中开启。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "连接凭据使用 Android Keystore 加密保存。更换群机器人后，旧目标待发项将转为失败，需逐条确认重试。",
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
            title = { Text("切换为${mode.label}？") },
            text = {
                Text(
                    if (mode == ConnectionMode.GROUP_WEBHOOK) {
                        "群内成员将可看到汇报内容，不受管理员、普通用户或限定用户的私聊规则保护。切换会等待当前群发送结束、归档旧队列并暂停自动汇报；已有短信和授权配置会保留。请确认目标群和脱敏规则后，在设置中开启自动汇报。"
                    } else {
                        "将停止群汇报并归档旧队列；原短信、群连接信息和用户授权会保留。切换后请手动开启应用机器人长连接，私聊查询按角色检查权限。"
                    }
                )
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = { model.setConnectionMode(mode); pending = null }) {
                    Text("确认切换")
                }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { pending = null }) { Text("取消") } },
        )
    }
}

@Composable
internal fun AppConnectionPanel(model: BridgeViewModel, manageUsers: () -> Unit) {
    val config by model.settings.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val state by model.bridgeState.collectAsStateWithLifecycle()
    var draft by remember(config.botAppSecret, config.bridgeAppId, config.bridgeTenant) { mutableStateOf(config) }
    var secretVisible by remember { mutableStateOf(false) }
    val dirty = draft.bridgeAppId != config.bridgeAppId ||
        draft.botAppSecret != config.botAppSecret ||
        draft.bridgeTenant != config.bridgeTenant

    // 1. Live service status & direct controls right at top
    PanelCard(
        containerColor = if (config.bridgeEnabled) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        PanelHeader(
            title = "手机直连服务",
            icon = if (config.bridgeEnabled) Icons.Outlined.Sensors else Icons.Outlined.CloudOff,
            trailing = {
                StatusPill(
                    text = if (config.bridgeEnabled) "已开启" else "未运行",
                    tone = if (config.bridgeEnabled) BadgeTone.POSITIVE else BadgeTone.NEUTRAL,
                )
            },
        )
        Text(
            state,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(
                enabled = !busy && config.accessControlEnabled,
                onClick = { model.setBridgeEnabled(true) },
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    if (config.bridgeEnabled) Icons.Outlined.Refresh else Icons.Outlined.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(if (config.bridgeEnabled) "恢复连接" else "开启飞书直连", maxLines = 1)
            }
            if (config.bridgeEnabled) {
                OutlinedButton(
                    enabled = !busy,
                    onClick = { model.setBridgeEnabled(false) },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Outlined.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("停止服务", maxLines = 1)
                }
            }
        }
    }

    // 2. Compact credentials card (no wasted secret-toggle row, side-by-side save/test)
    PanelCard {
        PanelHeader("应用凭据（本机加密）", Icons.Outlined.Key)
        Field(
            label = "应用 App ID",
            value = draft.bridgeAppId,
            placeholder = "cli_xxxxxxxx",
        ) { draft = draft.copy(bridgeAppId = it.trim()) }
        SecretField(
            label = "应用 App Secret",
            value = draft.botAppSecret,
            visible = secretVisible,
            onToggleVisible = { secretVisible = !secretVisible },
        ) { draft = draft.copy(botAppSecret = it.trim()) }
        Field(
            label = "租户 tenant_key（首次可留空）",
            value = draft.bridgeTenant,
            placeholder = "私聊机器人 /whoami 获取",
        ) { draft = draft.copy(bridgeTenant = it.trim()) }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                enabled = !busy,
                onClick = { model.saveBridge(draft) },
                modifier = Modifier.weight(1f),
            ) {
                Text(if (dirty) "保存修改" else "保存配置", maxLines = 1)
            }
            OutlinedButton(
                enabled = !busy,
                onClick = model::testBridge,
                modifier = Modifier.weight(1f),
            ) {
                Text("测试凭据", maxLines = 1)
            }
        }
        Text(
            "更换 App ID 或 tenant_key 会清空旧授权；详细权限清单见右上角「指南」。",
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
                "管理用户、角色与通知规则",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            StatusPill("${config.users.size} 位用户", BadgeTone.PRIMARY)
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
            text = "群自动汇报当前处于暂停状态，确认目标群后可前往开启。",
            tone = BadgeTone.WARNING,
            icon = Icons.Outlined.PauseCircle,
            actionLabel = "去设置",
            onAction = openSettings,
        )
    }

    PanelCard {
        PanelHeader("群机器人配置", Icons.Outlined.SmartToy)
        SecretField(
            label = "Webhook 地址",
            value = draft.webhook,
            visible = visible,
            onToggleVisible = { visible = !visible },
            isError = !valid,
            supportingText = if (valid) null else "仅支持飞书 / Lark 官方 HTTPS 地址",
        ) { draft = draft.copy(webhook = it.trim()) }
        SecretField(
            label = "签名密钥（可选）",
            value = draft.secret,
            visible = visible,
            onToggleVisible = { visible = !visible },
        ) { draft = draft.copy(secret = it.trim()) }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field(
                label = "前缀 / 关键词",
                value = draft.prefix,
                modifier = Modifier.weight(1f),
            ) { draft = draft.copy(prefix = it.take(100)) }
            Field(
                label = "设备名称",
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
                modifier = Modifier.weight(1f),
            ) {
                Text(if (dirty) "保存修改" else "保存配置", maxLines = 1)
            }
            OutlinedButton(
                enabled = !busy && !dirty && RelayRules.validWebhook(config.webhook),
                onClick = test,
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.AutoMirrored.Outlined.Send, null, Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("测试连接", maxLines = 1)
            }
        }
        Text(
            if (dirty) "有未保存修改，保存后即可发送测试消息。"
            else "连接信息由本机 Keystore 加密保存；详细说明见右上角「指南」。",
            style = MaterialTheme.typography.labelSmall,
            color = if (dirty) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
