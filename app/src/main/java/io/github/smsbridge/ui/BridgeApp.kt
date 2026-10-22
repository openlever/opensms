package io.github.smsbridge.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.smsbridge.BuildConfig
import io.github.smsbridge.core.RelayRules
import io.github.smsbridge.data.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private data class Destination(val title: String, val icon: ImageVector)
private val destinations = listOf(
    Destination("概览", Icons.Outlined.Dashboard), Destination("短信", Icons.Outlined.Sms),
    Destination("机器人", Icons.Outlined.SmartToy), Destination("设置", Icons.Outlined.Settings),
    Destination("权限", Icons.Outlined.AdminPanelSettings),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BridgeApp(
    model: BridgeViewModel, smsGranted: Boolean, notificationsGranted: Boolean,
    permissionMessage: String, dismissPermissionMessage: () -> Unit, onEnable: () -> Unit,
    onImport: () -> Unit, onAppSettings: () -> Unit, onBatterySettings: () -> Unit,
) = BridgeTheme {
    val config by model.settings.collectAsStateWithLifecycle()
    val stats by model.stats.collectAsStateWithLifecycle()
    val messages by model.messages.collectAsStateWithLifecycle()
    val query by model.query.collectAsStateWithLifecycle()
    val filter by model.filter.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var consent by rememberSaveable { mutableStateOf(false) }
    var importConfirm by rememberSaveable { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(model) { model.notices.collect { snack.showSnackbar(it) } }
    val toggle: (Boolean) -> Unit = { if (it) consent = true else model.setMonitoring(false) }
    Scaffold(
        topBar = { CenterAlignedTopAppBar(title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Forum, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("短信桥", fontWeight = FontWeight.SemiBold)
            }
        }) },
        bottomBar = {
            NavigationBar {
                destinations.forEachIndexed { index, item ->
                    NavigationBarItem(selected = selected == index, onClick = { selected = index },
                        icon = { Icon(item.icon, contentDescription = null) }, label = { Text(item.title) })
                }
            }
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (config.storageError) Notice("无法解密本机配置。监听已关闭，请重新保存机器人与规则。", true)
            when (selected) {
                0 -> Overview(config, stats, smsGranted, busy, toggle, { selected = 2 }, { selected = 1 }, onAppSettings)
                1 -> Messages(messages, stats.total, query, filter, { model.query.value = it }, { model.filter.value = it },
                    { selectedId = it.id; model.markRead(it.id) }, { importConfirm = true })
                2 -> BotSettings(config, busy, model::save, model::testConnection)
                3 -> Preferences(config, busy, smsGranted, notificationsGranted, toggle, model::save,
                    onAppSettings, onBatterySettings, { importConfirm = true }, model::resumeQueue)
                4 -> FeishuAccessScreen(model)
            }
        }
    }
    if (consent) AlertDialog(
        onDismissRequest = { consent = false }, icon = { Icon(Icons.Outlined.PrivacyTip, null) },
        title = { Text("开启短信监听") },
        text = { Text(if (config.accessControlEnabled)
            "新短信将保存在本机。飞书权限模式下，已授权用户可通过机器人私聊在各自角色范围内查询；不会通过旧 Webhook 向整群发送正文。"
            else if (config.autoForward && RelayRules.validWebhook(config.webhook))
            "新收到的短信会保存在本机，并按已保存规则转发到机器人所在群。群内成员可看到转发内容；当前${if (config.redactCodes) "已开启" else "未开启"}数字脱敏。你可以随时停止。"
            else "新收到的短信将保存在本应用的本地归档中。保存有效机器人地址并开启自动转发后，新短信将按规则发送到该群。") },
        confirmButton = { TextButton(enabled = !busy, onClick = { consent = false; onEnable() }) { Text("同意并开启") } },
        dismissButton = { TextButton(onClick = { consent = false }) { Text("取消") } },
    )
    if (importConfirm) AlertDialog(
        onDismissRequest = { importConfirm = false }, title = { Text("导入历史短信") },
        text = { Text("读取系统收件箱最近 1000 条短信并保存副本；重复记录会跳过。导入不会自动转发，也不会修改系统短信。") },
        confirmButton = { TextButton(enabled = !busy, onClick = { importConfirm = false; onImport() }) { Text("授权并导入") } },
        dismissButton = { TextButton(onClick = { importConfirm = false }) { Text("取消") } },
    )
    if (permissionMessage.isNotEmpty()) AlertDialog(
        onDismissRequest = dismissPermissionMessage, title = { Text("权限提示") }, text = { Text(permissionMessage) },
        confirmButton = { TextButton(onClick = { dismissPermissionMessage(); onAppSettings() }) { Text("应用设置") } },
        dismissButton = { TextButton(onClick = dismissPermissionMessage) { Text("知道了") } },
    )
    selectedId?.let { id ->
        val record = messages.firstOrNull { it.id == id }
        if (record != null) MessageDetail(record, busy, !config.accessControlEnabled, { selectedId = null },
            { model.delete(id); selectedId = null }, { model.retry(id); selectedId = null })
        else LaunchedEffect(id) { selectedId = null }
    }
}

@Composable
private fun PageTitle(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Overview(config: RelaySettings, stats: MessageStats, granted: Boolean, busy: Boolean,
    toggle: (Boolean) -> Unit, bot: () -> Unit, inbox: () -> Unit, settings: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        PageTitle("让消息，及时抵达", "从手机收件箱，到你的飞书工作群。")
        ElevatedCard(shape = RoundedCornerShape(28.dp), colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Icon(if (config.monitoring && granted) Icons.Outlined.Sensors else Icons.Outlined.PauseCircle,
                    null, Modifier.size(36.dp))
                Text(if (config.monitoring && granted) "短信监听已开启" else if (config.monitoring) "监听需要短信权限" else "准备好连接消息了吗？",
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(when {
                    !granted -> "首次开启需要你的短信授权。"
                    !config.monitoring -> "开启后自动归档新短信，按你的规则转发。"
                    config.accessControlEnabled -> "新短信仅本地归档，飞书用户按分配的角色私聊查询。"
                    !config.autoForward -> "当前只归档，自动转发已暂停。"
                    !RelayRules.validWebhook(config.webhook) -> "已在本机归档，配置机器人即可转发新短信。"
                    else -> "按已保存的规则处理新短信。网络恢复后将继续发送。"
                }, style = MaterialTheme.typography.bodyMedium)
                Button(enabled = !busy, onClick = { toggle(!config.monitoring) }) {
                    Icon(if (config.monitoring) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, null)
                    Spacer(Modifier.width(8.dp)); Text(if (config.monitoring) "停止监听" else "开启监听")
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Metric("已归档", stats.total, Modifier.weight(1f))
            Metric("已送达", stats.sent, Modifier.weight(1f))
            Metric("待处理", stats.pending + stats.failed, Modifier.weight(1f))
        }
        SectionCard("连接检查", Icons.Outlined.FactCheck) {
            if (config.accessControlEnabled) Text("飞书用户授权与应用机器人连接请在「权限」页配置。旧群 Webhook 正文转发已暂停。", style = MaterialTheme.typography.bodySmall)
            StatusLine("接收短信权限", if (granted) "已授权" else "待授权", granted)
            StatusLine("飞书机器人", if (RelayRules.validWebhook(config.webhook)) "已配置" else "待配置", RelayRules.validWebhook(config.webhook))
            StatusLine("数字脱敏", if (config.redactCodes) "已开启" else "已关闭", config.redactCodes)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = bot) { Text("配置机器人") }
                TextButton(onClick = settings) { Text("检查权限") }
            }
        }
        OutlinedButton(onClick = inbox, modifier = Modifier.fillMaxWidth()) { Text("查看短信与发送记录") }
        Notice("长期接收依靠系统短信广播和持久化任务。强行停止应用、厂商省电策略与系统敏感短信保护可能影响及时性。")
    }
}

@Composable
private fun Metric(label: String, value: Int, modifier: Modifier) {
    Card(modifier, shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(value.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun Messages(records: List<SmsRecord>, total: Int, query: String, filter: String,
    onQuery: (String) -> Unit, onFilter: (String) -> Unit, open: (SmsRecord) -> Unit, importHistory: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageTitle("短信归档", "共 $total 条记录 · 当前结果最多显示最近 500 条")
        OutlinedTextField(query, onQuery, label = { Text("搜索号码或短信内容") },
            leadingIcon = { Icon(Icons.Outlined.Search, null) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("" to "全部", DeliveryState.PENDING to "待发送", DeliveryState.SENDING to "发送中",
                DeliveryState.SENT to "已送达", DeliveryState.FAILED to "失败", DeliveryState.ARCHIVED to "仅归档",
                DeliveryState.FILTERED to "已过滤").forEach { (key, label) ->
                FilterChip(selected = filter == key, onClick = { onFilter(key) }, label = { Text(label) })
            }
        }
        TextButton(onClick = importHistory) { Icon(Icons.Outlined.Download, null); Spacer(Modifier.width(8.dp)); Text("导入历史短信（仅本地）") }
        if (records.isEmpty()) {
            Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Outlined.MarkunreadMailbox, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(16.dp))
                Text("这里还没有短信", style = MaterialTheme.typography.titleMedium)
                Text("开启监听后接收新短信，或导入历史收件箱。", style = MaterialTheme.typography.bodySmall)
            }
        } else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
            items(records, key = { it.id }) { message ->
                Card(onClick = { open(message) }, shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(message.sender.ifBlank { "未知发送者" }, fontWeight = if (message.isRead) FontWeight.Medium else FontWeight.Bold,
                                modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            DeliveryBadge(message.status)
                        }
                        Text(message.body, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        Text("${formatTime(message.receivedAt)} · ${if (message.source == "import") "历史导入" else "实时接收"}",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun BotSettings(config: RelaySettings, busy: Boolean, save: (RelaySettings) -> Unit, test: () -> Unit) {
    var draft by remember(config.copy(monitoring = false)) { mutableStateOf(config) }
    var visible by remember { mutableStateOf(false) }
    val valid = draft.webhook.isBlank() || RelayRules.validWebhook(draft.webhook)
    val dirty = draft.copy(monitoring = false) != config.copy(monitoring = false)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        PageTitle("连接飞书机器人", "把每条重要消息，送到指定群组。")
        if (config.accessControlEnabled) Notice("这是旧版群 Webhook 设置。权限模式下不会向整群发送短信正文；请在「权限」页配置应用机器人。此处连接测试仍只发送不含短信的测试文本。")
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
}

@Composable
private fun Preferences(config: RelaySettings, busy: Boolean, granted: Boolean, notifications: Boolean,
    toggle: (Boolean) -> Unit, save: (RelaySettings) -> Unit, appSettings: () -> Unit, battery: () -> Unit,
    importHistory: () -> Unit, resume: () -> Unit) {
    var draft by remember(config.copy(monitoring = false)) { mutableStateOf(config) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        PageTitle("按你的方式工作", "规则、权限与后台运行状态。")
        SectionCard("监听与转发", Icons.Outlined.Tune) {
            ToggleRow("短信监听", "保存新收到的短信，开启时会请求授权", config.monitoring, !busy, toggle)
            ToggleRow("旧群自动转发", "仅在关闭飞书权限模式后生效", draft.autoForward, !busy) { draft = draft.copy(autoForward = it) }
            ToggleRow("隐藏 4–8 位数字", "发送前替换独立数字串；可能包含金额等非验证码", draft.redactCodes, !busy) { draft = draft.copy(redactCodes = it) }
            Field("发送者包含（可选）", draft.senderRule) { draft = draft.copy(senderRule = it.take(200)) }
            Field("正文包含（可选）", draft.bodyRule) { draft = draft.copy(bodyRule = it.take(200)) }
            Text("留空时匹配全部；两个条件均填写时，须同时满足。规则在新短信入库时生效，已排队内容保留入队时的脱敏结果。",
                style = MaterialTheme.typography.bodySmall)
            Button(enabled = !busy, onClick = { save(draft) }, modifier = Modifier.fillMaxWidth()) { Text("保存转发规则") }
        }
        SectionCard("后台运行检查", Icons.Outlined.Shield) {
            StatusLine("短信权限", if (granted) "已授权" else "未授权", granted)
            StatusLine("通知权限", if (notifications) "已授权" else "未授权", notifications)
            Text("系统：Android ${Build.VERSION.RELEASE} / API ${Build.VERSION.SDK_INT}", style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = appSettings, modifier = Modifier.fillMaxWidth()) { Text("管理应用权限与通知") }
            OutlinedButton(onClick = battery, modifier = Modifier.fillMaxWidth()) { Text("打开系统电池优化设置") }
            Text("部分手机需额外允许自启动、后台运行。重启后广播监听配置和队列会保留；重新打开应用可恢复常驻通知。强行停止后需手动打开。",
                style = MaterialTheme.typography.bodySmall)
            if (config.monitoring) FilledTonalButton(enabled = !busy, onClick = { toggle(true) }) { Text("恢复常驻监听通知") }
            TextButton(onClick = resume) { Text("检查待发送队列") }
        }
        SectionCard("本地数据", Icons.Outlined.Storage) {
            Text("本地保存收到的原始短信；数字脱敏仅作用于转发正文。删除操作只影响本应用副本。", style = MaterialTheme.typography.bodyMedium)
            TextButton(enabled = !busy, onClick = importHistory) { Text("导入历史收件箱") }
        }
        if (Build.VERSION.SDK_INT >= 37) Notice("Android 17 对部分验证码短信增加最多三小时的广播和查询延迟。普通应用无法保证实时读取此类短信。", true)
        Notice("最低支持 Android 10，适配至 API 36，并对更新系统保留兼容提示。离线发送受系统调度影响；网络超时重试可能重复送达，消息 ID 可用于核对。")
        Text("短信桥 ${BuildConfig.VERSION_NAME} · 原生 Android / Material 3", style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun MessageDetail(record: SmsRecord, busy: Boolean, allowGroupForward: Boolean, dismiss: () -> Unit, delete: () -> Unit, retry: () -> Unit) {
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmSend by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = dismiss, title = { Text(record.sender.ifBlank { "短信详情" }) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DeliveryBadge(record.status)
                Text(formatTime(record.receivedAt), style = MaterialTheme.typography.bodySmall)
                Text("订阅 ID：${record.subscriptionId} · 尝试 ${record.attempts} 次", style = MaterialTheme.typography.bodySmall)
                Text("消息 ID：${record.id.take(12)}", style = MaterialTheme.typography.bodySmall)
                SelectionContainer { Text(record.body) }
                if (record.lastError.isNotBlank()) Text(record.lastError, color = MaterialTheme.colorScheme.error)
                if (record.payload.isNotBlank()) {
                    HorizontalDivider()
                    Text("转发内容预览", style = MaterialTheme.typography.labelLarge)
                    SelectionContainer { Text(record.payload, style = MaterialTheme.typography.bodySmall) }
                }
                if (allowGroupForward) TextButton(enabled = !busy && record.status !in setOf(DeliveryState.SENDING, DeliveryState.SENT, DeliveryState.PENDING),
                    onClick = { confirmSend = true }) { Text("按当前配置发送 / 重试") }
                else Text("权限模式下，请在机器人私聊发送 /retry ${record.id.take(12)}；系统将重新核对请求人的权限。", style = MaterialTheme.typography.bodySmall)
                TextButton(enabled = !busy && record.status != DeliveryState.SENDING, onClick = { confirmDelete = true }) {
                    Text("删除本地副本", color = MaterialTheme.colorScheme.error)
                }
            }
        }, confirmButton = { TextButton(onClick = dismiss) { Text("关闭") } })
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text("删除这条记录？") },
        text = { Text("只删除本应用的短信副本，已发送的群消息和系统短信不受影响。") },
        confirmButton = { TextButton(onClick = delete) { Text("删除") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } })
    if (confirmSend) AlertDialog(onDismissRequest = { confirmSend = false }, title = { Text("发送到当前机器人所在群？") },
        text = { Text("将按当前保存的机器人与脱敏配置发送这条短信。手动发送会忽略发送者与正文过滤条件；群成员可看到转发内容。") },
        confirmButton = { TextButton(onClick = retry) { Text("确认发送") } },
        dismissButton = { TextButton(onClick = { confirmSend = false }) { Text("取消") } })
}

@Composable
private fun SectionCard(title: String, icon: ImageVector, content: @Composable ColumnScope.() -> Unit) {
    Card(shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            content()
        }
    }
}

@Composable
private fun Field(label: String, value: String, change: (String) -> Unit) {
    OutlinedTextField(value, change, modifier = Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true)
}

@Composable
private fun ToggleRow(title: String, subtitle: String, value: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = value, onCheckedChange = change, enabled = enabled)
    }
}

@Composable
private fun StatusLine(label: String, status: String, good: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Icon(if (good) Icons.Outlined.CheckCircle else Icons.Outlined.Info, null, Modifier.size(18.dp),
            tint = if (good) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
        Spacer(Modifier.width(6.dp)); Text(status, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun Notice(text: String, error: Boolean = false) {
    Surface(color = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Text(text, Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun DeliveryBadge(state: String) {
    val label = when (state) {
        DeliveryState.PENDING -> "待发送"; DeliveryState.SENDING -> "发送中"; DeliveryState.SENT -> "已送达"
        DeliveryState.FAILED -> "发送失败"; DeliveryState.FILTERED -> "已过滤"; else -> "仅归档"
    }
    Surface(shape = RoundedCornerShape(8.dp), color = if (state == DeliveryState.FAILED) MaterialTheme.colorScheme.errorContainer
        else MaterialTheme.colorScheme.secondaryContainer) { Text(label, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall) }
}

private fun formatTime(time: Long): String = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")
    .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(time))
