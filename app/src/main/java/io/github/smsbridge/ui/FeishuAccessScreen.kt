package io.github.smsbridge.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.smsbridge.access.*

@Composable
fun FeishuAccessScreen(model: BridgeViewModel) {
    val config by model.settings.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<FeishuUserGrant?>(null) }
    var creating by remember { mutableStateOf(false) }
    var pickingContact by remember { mutableStateOf(false) }
    var selectedContact by remember { mutableStateOf<DirectoryMember?>(null) }
    var contactOrigin by remember { mutableStateOf<DirectoryIdentity?>(null) }
    var removing by remember { mutableStateOf<FeishuUserGrant?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Text("飞书用户权限", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("使用真实 open_id 分配角色，短信查询结果仅通过机器人私聊返回。", style = MaterialTheme.typography.bodyMedium)
        AccessCard("访问控制") {
            Text("当前连接：${config.connectionMode.label}。在「机器人」页切换连接方式。群 Webhook 为单向汇报，群消息不按这里的角色限制。", style = MaterialTheme.typography.bodySmall)
            Text("管理员：可查看全部历史、分页搜索、删除本地副本、控制监听。\n普通用户：仅最近15分钟最新5条。\n限定用户：仅正则命中的最近15分钟最新5条。\n所有已授权用户：连通性测试及本人可见范围内重试。",
                style = MaterialTheme.typography.bodySmall)
        }
        AppConnectionPanel(model)
        AutomationPanel(model)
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
            SelectionContainer { Text("/help\n/whoami\n/sms [关键词]\n/detail 短信ID [内容页]\n/test\n/retry [短信ID]\n/status\n\n管理员：\n/history [页码] [关键词]\n/delete 短信ID\n/monitor on 或 off\n/send 号码 正文\n/confirm 确认码\n/cancel 确认码\n/sendstatus 确认码", style = MaterialTheme.typography.bodySmall) }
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
}

@Composable
private fun GrantDialog(initial: FeishuUserGrant, editing: Boolean, dismiss: () -> Unit, save: (FeishuUserGrant) -> Unit) {
    var draft by remember(initial.openId) { mutableStateOf(initial) }
    var error by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = dismiss, title = { Text(if (editing) "编辑飞书用户" else "添加飞书用户") }, text = {
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(draft.openId, { draft = draft.copy(openId = it.trim()) }, label = { Text("飞书 open_id") },
                singleLine = true, enabled = !editing, modifier = Modifier.fillMaxWidth())
            Field("备注名称", draft.name) { draft = draft.copy(name = it.take(80)) }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FeishuRole.entries.forEach { role -> FilterChip(draft.role == role, { draft = draft.copy(role = role) }, label = { Text(role.label) }) }
            }
            if (draft.role == FeishuRole.RESTRICTED) {
                Field("标题正则（可选）", draft.titlePattern) { draft = draft.copy(titlePattern = it.take(500)) }
                Field("正文正则（可选）", draft.bodyPattern) { draft = draft.copy(bodyPattern = it.take(500)) }
                Text("至少填写一项，任意一项命中即允许查看。RE2语法，例如：订单|工单；(?i)bank。无规则时拒绝访问。", style = MaterialTheme.typography.bodySmall)
            }
            if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { TextButton(onClick = {
        runCatching { AccessPolicy.validate(draft) }.onSuccess { save(draft) }.onFailure { error = it.message.orEmpty() }
    }) { Text("保存授权") } }, dismissButton = { TextButton(onClick = dismiss) { Text("取消") } })
}
