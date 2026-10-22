package io.github.smsbridge.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.smsbridge.access.*
import java.security.SecureRandom
import java.util.Base64

@Composable
fun FeishuAccessScreen(model: BridgeViewModel) {
    val config by model.settings.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val state by model.bridgeState.collectAsStateWithLifecycle()
    var draft by remember(config.bridgeUrl, config.bridgeToken, config.bridgeAppId, config.bridgeTenant) { mutableStateOf(config) }
    var secretVisible by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<FeishuUserGrant?>(null) }
    var creating by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<FeishuUserGrant?>(null) }
    var disableConfirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Text("飞书用户权限", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("使用真实 open_id 分配角色，短信查询结果仅通过机器人私聊返回。", style = MaterialTheme.typography.bodyMedium)
        AccessCard("访问控制") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("权限模式", fontWeight = FontWeight.SemiBold)
                    Text("开启后暂停旧 Webhook 的整群短信正文转发", style = MaterialTheme.typography.bodySmall)
                }
                Switch(config.accessControlEnabled, enabled = !busy, onCheckedChange = {
                    if (it) model.setAccessMode(true) else disableConfirm = true
                })
            }
            Text("管理员：可查看全部历史、分页搜索、删除本地副本、控制监听。\n普通用户：仅最近15分钟最新5条。\n限定用户：仅正则命中的最近15分钟最新5条。\n所有已授权用户：连通性测试及本人可见范围内重试。",
                style = MaterialTheme.typography.bodySmall)
        }
        AccessCard("设备配对与连接") {
            Text("部署项目中的 bridge 服务；App Secret 只配置在服务端。这里填写设备配对信息。", style = MaterialTheme.typography.bodySmall)
            AccessField("权限服务 HTTPS 根地址", draft.bridgeUrl) { draft = draft.copy(bridgeUrl = it.trim()) }
            AccessField("应用 App ID", draft.bridgeAppId) { draft = draft.copy(bridgeAppId = it.trim()) }
            AccessField("租户 tenant_key", draft.bridgeTenant) { draft = draft.copy(bridgeTenant = it.trim()) }
            OutlinedTextField(draft.bridgeToken, { draft = draft.copy(bridgeToken = it.trim()) }, label = { Text("设备配对令牌") },
                visualTransformation = if (secretVisible) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { secretVisible = !secretVisible }) { Text(if (secretVisible) "隐藏令牌" else "显示令牌") }
                TextButton(enabled = !busy, onClick = {
                    val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
                    draft = draft.copy(bridgeToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes))
                }) { Text("生成配对令牌") }
            }
            Text("将相同令牌填入服务端 DEVICE_TOKEN；不要将它发给普通用户。/whoami 可获取本人 open_id 与 tenant_key。变更 App ID 或租户会清空旧用户授权。", style = MaterialTheme.typography.bodySmall)
            Button(enabled = !busy, onClick = { model.saveBridge(draft) }, modifier = Modifier.fillMaxWidth()) { Text("保存配对配置") }
            OutlinedButton(enabled = !busy, onClick = model::testBridge, modifier = Modifier.fillMaxWidth()) { Text("测试服务连通性") }
            Text(state, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(enabled = !busy && config.accessControlEnabled, onClick = { model.setBridgeEnabled(true) }) {
                    Text(if (config.bridgeEnabled) "恢复连接" else "开启权限服务")
                }
                TextButton(enabled = !busy && config.bridgeEnabled, onClick = { model.setBridgeEnabled(false) }) { Text("停止") }
            }
        }
        AccessCard("已授权用户 · ${config.users.size}") {
            Button(enabled = !busy, onClick = { creating = true }) { Text("添加飞书用户") }
            if (config.users.isEmpty()) Text("尚未授权任何用户。先让使用者私聊机器人 /whoami，再添加其 open_id。", style = MaterialTheme.typography.bodySmall)
            config.users.sortedWith(compareBy<FeishuUserGrant> { it.role.ordinal }.thenBy { it.name }).forEach { user ->
                HorizontalDivider()
                Text("${user.name.ifBlank { "未命名用户" }} · ${user.role.label}${if (!user.enabled) "（已停用）" else ""}", fontWeight = FontWeight.Medium)
                SelectionContainer { Text(user.openId, style = MaterialTheme.typography.bodySmall) }
                if (user.role == FeishuRole.RESTRICTED) {
                    Text("标题：${user.titlePattern.ifBlank { "未设置" }}\n正文：${user.bodyPattern.ifBlank { "未设置" }}", style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(enabled = !busy, onClick = { editing = user }) { Text("编辑") }
                    TextButton(enabled = !busy, onClick = { model.saveGrant(user.copy(enabled = !user.enabled)) }) { Text(if (user.enabled) "停用" else "启用") }
                    TextButton(enabled = !busy, onClick = { removing = user }) { Text("撤销") }
                }
            }
        }
        AccessCard("私聊命令") {
            SelectionContainer { Text("/whoami\n/sms [关键词]\n/detail 短信ID [内容页]\n/test\n/retry [短信ID]\n/status\n\n管理员：\n/history [页码] [关键词]\n/delete 短信ID\n/monitor on 或 off", style = MaterialTheme.typography.bodySmall) }
            Text("/retry 不带ID时重查当前可见短信，带ID时重发该条可见短信。每次都会重新检查角色、时间和正则。标题取正文首个非空行，正则命中即允许查看整条。",
                style = MaterialTheme.typography.bodySmall)
        }
        Text("手机本地界面是持有人的管理控制台。飞书用户授权约束远程机器人访问；未登记者不能查询短信。开机后请在前台恢复权限服务。", style = MaterialTheme.typography.bodySmall)
    }
    if (creating || editing != null) GrantDialog(editing ?: FeishuUserGrant(""), !creating,
        { creating = false; editing = null }, { model.saveGrant(it); creating = false; editing = null })
    removing?.let { user -> AlertDialog(onDismissRequest = { removing = null }, title = { Text("撤销用户授权？") },
        text = { Text("${user.name.ifBlank { user.openId }} 将无法继续查询或重试短信。已经发送的飞书消息仍保留。") },
        confirmButton = { TextButton(onClick = { model.removeGrant(user.openId); removing = null }) { Text("撤销") } },
        dismissButton = { TextButton(onClick = { removing = null }) { Text("取消") } }) }
    if (disableConfirm) AlertDialog(onDismissRequest = { disableConfirm = false }, title = { Text("关闭飞书权限模式？") },
        text = { Text("将停止按用户授权的服务。旧版群 Webhook 正文转发会按已保存规则恢复，群成员可能看到全部转发内容。") },
        confirmButton = { TextButton(onClick = { disableConfirm = false; model.setAccessMode(false) }) { Text("确认关闭") } },
        dismissButton = { TextButton(onClick = { disableConfirm = false }) { Text("取消") } })
}

@Composable
private fun GrantDialog(initial: FeishuUserGrant, editing: Boolean, dismiss: () -> Unit, save: (FeishuUserGrant) -> Unit) {
    var draft by remember(initial.openId) { mutableStateOf(initial) }
    var error by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = dismiss, title = { Text(if (editing) "编辑飞书用户" else "添加飞书用户") }, text = {
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(draft.openId, { draft = draft.copy(openId = it.trim()) }, label = { Text("飞书 open_id") },
                singleLine = true, enabled = !editing, modifier = Modifier.fillMaxWidth())
            AccessField("备注名称", draft.name) { draft = draft.copy(name = it.take(80)) }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FeishuRole.entries.forEach { role -> FilterChip(draft.role == role, { draft = draft.copy(role = role) }, label = { Text(role.label) }) }
            }
            if (draft.role == FeishuRole.RESTRICTED) {
                AccessField("标题正则（可选）", draft.titlePattern) { draft = draft.copy(titlePattern = it.take(500)) }
                AccessField("正文正则（可选）", draft.bodyPattern) { draft = draft.copy(bodyPattern = it.take(500)) }
                Text("至少填写一项，任意一项命中即允许查看。RE2语法，例如：订单|工单；(?i)bank。无规则时拒绝访问。", style = MaterialTheme.typography.bodySmall)
            }
            if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { TextButton(onClick = {
        runCatching { AccessPolicy.validate(draft) }.onSuccess { save(draft) }.onFailure { error = it.message.orEmpty() }
    }) { Text("保存授权") } }, dismissButton = { TextButton(onClick = dismiss) { Text("取消") } })
}

@Composable
private fun AccessCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}
@Composable
private fun AccessField(label: String, value: String, change: (String) -> Unit) {
    OutlinedTextField(value, change, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
}
