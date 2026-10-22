package io.github.smsbridge.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.smsbridge.core.ConnectionMode
import io.github.smsbridge.core.RelayRules
import io.github.smsbridge.data.RelaySettings

@Composable
fun ConnectionsScreen(model: BridgeViewModel, manageUsers: () -> Unit) {
    val config by model.settings.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    var pending by remember { mutableStateOf<ConnectionMode?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Text("连接飞书", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("选择应用机器人长连接或群 Webhook，使用各自的连接信息。", style = MaterialTheme.typography.bodyMedium)
        ConnectionMode.entries.forEach { mode ->
            OutlinedCard(enabled = !busy, onClick = { if (mode != config.connectionMode) pending = mode }, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp)) {
                    RadioButton(selected = mode == config.connectionMode, onClick = { if (!busy && mode != config.connectionMode) pending = mode }, enabled = !busy)
                    Column(Modifier.weight(1f).padding(start = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(mode.label, fontWeight = FontWeight.SemiBold)
                        Text(if (mode == ConnectionMode.APP_LONG_CONNECTION) "App ID + App Secret · 私聊指令、角色权限、组织通讯录选人"
                            else "群 Webhook + 可选签名 · 单向短信汇报、队列和失败重试", style = MaterialTheme.typography.bodySmall)
                        if (mode == config.connectionMode) Text("当前方式", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        when (config.connectionMode) {
            ConnectionMode.APP_LONG_CONNECTION -> {
                AppConnectionPanel(model)
                FilledTonalButton(enabled = !busy, onClick = manageUsers, modifier = Modifier.fillMaxWidth()) { Text("管理用户、角色与正则") }
            }
            ConnectionMode.GROUP_WEBHOOK -> {
                Text("Webhook 不接收私聊命令；群成员可看到汇报内容，不使用个人角色权限。切换后自动汇报保持暂停，请确认目标群后到「设置」开启。", style = MaterialTheme.typography.bodySmall)
                WebhookConnectionContent(config, busy, model::save, model::testConnection)
            }
        }
    }
    pending?.let { mode ->
        AlertDialog(onDismissRequest = { if (!busy) pending = null }, title = { Text("切换为${mode.label}？") },
            text = { Text(if (mode == ConnectionMode.GROUP_WEBHOOK)
                "群内成员将可看到汇报内容，不受管理员、普通用户或限定用户的私聊规则保护。切换会等待当前群发送结束、归档旧队列并暂停自动汇报；已有短信和授权配置会保留。请确认目标群和脱敏规则后，在设置中开启自动汇报。"
                else "将停止群汇报并归档旧队列；原短信、群连接信息和用户授权会保留。切换后请手动开启应用机器人长连接，私聊查询按角色检查权限。") },
            confirmButton = { TextButton(enabled = !busy, onClick = { model.setConnectionMode(mode); pending = null }) { Text("确认切换") } },
            dismissButton = { TextButton(enabled = !busy, onClick = { pending = null }) { Text("取消") } })
    }
}

@Composable
internal fun AppConnectionPanel(model: BridgeViewModel) {
    val config by model.settings.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val state by model.bridgeState.collectAsStateWithLifecycle()
    var draft by remember(config.botAppSecret, config.bridgeAppId, config.bridgeTenant) { mutableStateOf(config) }
    var secretVisible by remember { mutableStateOf(false) }
    AccessCard("手机直连 · 无需服务器") {
        Text("在飞书开放平台创建企业自建应用，开启机器人；选择长连接接收事件并发布应用。应用密钥由本机加密保存。", style = MaterialTheme.typography.bodySmall)
        Field("应用 App ID", draft.bridgeAppId) { draft = draft.copy(bridgeAppId = it.trim()) }
        OutlinedTextField(draft.botAppSecret, { draft = draft.copy(botAppSecret = it.trim()) }, label = { Text("应用 App Secret") },
            visualTransformation = if (secretVisible) VisualTransformation.None else PasswordVisualTransformation(),
            singleLine = true, modifier = Modifier.fillMaxWidth())
        TextButton(onClick = { secretVisible = !secretVisible }) { Text(if (secretVisible) "隐藏密钥" else "显示密钥") }
        Field("租户 tenant_key（首次可留空）", draft.bridgeTenant) { draft = draft.copy(bridgeTenant = it.trim()) }
        Text("首次：保存凭据并开启直连 → 私聊机器人 /whoami → 填入返回的 tenant_key 并保存 → 添加 open_id 与角色 → 恢复连接。租户留空时只开放身份与帮助。更换应用或租户会清空旧授权。", style = MaterialTheme.typography.bodySmall)
        Button(enabled = !busy, onClick = { model.saveBridge(draft) }, modifier = Modifier.fillMaxWidth()) { Text("保存应用配置") }
        OutlinedButton(enabled = !busy, onClick = model::testBridge, modifier = Modifier.fillMaxWidth()) { Text("测试已保存凭据") }
        Text(state, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(enabled = !busy && config.accessControlEnabled, onClick = { model.setBridgeEnabled(true) }) {
                Text(if (config.bridgeEnabled) "恢复连接" else "开启飞书直连")
            }
            TextButton(enabled = !busy && config.bridgeEnabled, onClick = { model.setBridgeEnabled(false) }) { Text("停止") }
        }
        Text("最小应用身份权限：im:message.p2p_msg:readonly、im:message:send_as_bot。订阅事件：im.message.receive_v1。", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun WebhookConnectionContent(config: RelaySettings, busy: Boolean, save: (RelaySettings) -> Unit, test: () -> Unit) {
    var draft by remember(config.copy(monitoring = false)) { mutableStateOf(config) }
    var visible by remember { mutableStateOf(false) }
    val valid = draft.webhook.isBlank() || RelayRules.validWebhook(draft.webhook)
    val dirty = draft.copy(monitoring = false) != config.copy(monitoring = false)
    Notice("在目标群中添加「自定义机器人」，复制 Webhook 并粘贴到下方。每个地址对应该机器人所在的一个群。")
    SectionCard("机器人连接", Icons.Outlined.SmartToy) {
        OutlinedTextField(draft.webhook, { draft = draft.copy(webhook = it.trim()) }, label = { Text("Webhook 地址") },
            modifier = Modifier.fillMaxWidth(), singleLine = true, isError = !valid,
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            supportingText = { Text(if (valid) "仅支持飞书 / Lark 官方 HTTPS 地址" else "地址格式不正确") })
        OutlinedTextField(draft.secret, { draft = draft.copy(secret = it.trim()) }, label = { Text("签名密钥（可选）") },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation())
        TextButton(onClick = { visible = !visible }) { Text(if (visible) "隐藏连接信息" else "显示连接信息") }
        Field("消息前缀 / 安全关键词", draft.prefix) { draft = draft.copy(prefix = it.take(100)) }
        Field("设备名称", draft.deviceLabel) { draft = draft.copy(deviceLabel = it.take(100)) }
        Text("机器人设置了安全关键词时，请在消息前缀中填写同一关键词。启用签名时，请同时填入密钥。", style = MaterialTheme.typography.bodySmall)
        Button(enabled = !busy && valid, onClick = { save(draft) }, modifier = Modifier.fillMaxWidth()) { Text("保存机器人配置") }
        OutlinedButton(enabled = !busy && !dirty && RelayRules.validWebhook(config.webhook), onClick = test,
            modifier = Modifier.fillMaxWidth()) { Icon(Icons.Outlined.Send, null); Spacer(Modifier.width(8.dp)); Text("发送连接测试消息") }
        if (dirty) Text("保存后即可测试连接。", style = MaterialTheme.typography.labelMedium)
    }
    Notice("连接信息使用本机 Keystore 加密保存。更换机器人后，旧目标的待发送记录会转为失败，需逐条确认重试。")
}
