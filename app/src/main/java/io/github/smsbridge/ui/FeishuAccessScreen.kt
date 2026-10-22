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

@Composable
fun FeishuAccessScreen(model: BridgeViewModel) {
    val config by model.settings.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val state by model.bridgeState.collectAsStateWithLifecycle()
    var draft by remember(config.botAppSecret, config.bridgeAppId, config.bridgeTenant) { mutableStateOf(config) }
    var secretVisible by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<FeishuUserGrant?>(null) }
    var creating by remember { mutableStateOf(false) }
    var pickingContact by remember { mutableStateOf(false) }
    var selectedContact by remember { mutableStateOf<DirectoryMember?>(null) }
    var contactOrigin by remember { mutableStateOf<DirectoryIdentity?>(null) }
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
        AccessCard("手机直连 · 无需服务器") {
            Text("在飞书开放平台创建企业自建应用，开启机器人；选择长连接接收事件并发布应用。应用密钥由本机加密保存。", style = MaterialTheme.typography.bodySmall)
            AccessField("应用 App ID", draft.bridgeAppId) { draft = draft.copy(bridgeAppId = it.trim()) }
            OutlinedTextField(draft.botAppSecret, { draft = draft.copy(botAppSecret = it.trim()) }, label = { Text("应用 App Secret") },
                visualTransformation = if (secretVisible) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true, modifier = Modifier.fillMaxWidth())
            TextButton(onClick = { secretVisible = !secretVisible }) { Text(if (secretVisible) "隐藏密钥" else "显示密钥") }
            AccessField("租户 tenant_key（首次可留空）", draft.bridgeTenant) { draft = draft.copy(bridgeTenant = it.trim()) }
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
        AccessCard("已授权用户 · ${config.users.size}") {
            Button(enabled = !busy && config.accessControlEnabled, onClick = { pickingContact = true }) { Text("从组织通讯录选择用户") }
            OutlinedButton(enabled = !busy, onClick = { creating = true }) { Text("手动添加 open_id") }
            Text("可按部门浏览并筛选已加载成员，自动填写姓名与 open_id。需额外开通通讯录只读权限和数据范围；/whoami 不需要这些权限。", style = MaterialTheme.typography.bodySmall)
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
            SelectionContainer { Text("/help\n/whoami\n/sms [关键词]\n/detail 短信ID [内容页]\n/test\n/retry [短信ID]\n/status\n\n管理员：\n/history [页码] [关键词]\n/delete 短信ID\n/monitor on 或 off", style = MaterialTheme.typography.bodySmall) }
            Text("/retry 不带ID时重查当前可见短信，带ID时重发该条可见短信。每次都会重新检查角色、时间和正则。标题取正文首行，正则命中即允许查看整条。",
                style = MaterialTheme.typography.bodySmall)
        }
        Text("手机本地界面是持有人的管理控制台。飞书用户授权约束远程机器人访问；未登记者不能查询短信。开机后请在前台恢复权限服务。", style = MaterialTheme.typography.bodySmall)
    }
    if (pickingContact) DirectoryPicker(model, { pickingContact = false }) { member, origin ->
        selectedContact = member; contactOrigin = origin; pickingContact = false
    }
    selectedContact?.let { member ->
        val initial = config.users.singleOrNull { it.openId == member.openId } ?: FeishuUserGrant(member.openId, member.name)
        GrantDialog(initial, true, { selectedContact = null; contactOrigin = null }, {
            model.saveGrant(it, contactOrigin); selectedContact = null; contactOrigin = null
        })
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
