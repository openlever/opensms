package io.github.smsbridge.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.smsbridge.core.ConnectionMode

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
