package io.github.smsbridge.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.smsbridge.access.*
import io.github.smsbridge.notify.NoticePolicy

@Composable
fun FeishuAccessScreen(
    model: BridgeViewModel,
    openConnections: () -> Unit,
    showCommandSheet: Boolean,
    onDismissCommandSheet: () -> Unit,
) {
    val config by model.settings.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()

    var subTab by rememberSaveable { mutableIntStateOf(0) }
    var roleFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<FeishuUserGrant?>(null) }
    var creating by remember { mutableStateOf(false) }
    var pickingContact by remember { mutableStateOf(false) }
    var selectedContact by remember { mutableStateOf<DirectoryMember?>(null) }
    var contactOrigin by remember { mutableStateOf<DirectoryIdentity?>(null) }
    var removing by remember { mutableStateOf<FeishuUserGrant?>(null) }

    val sortedUsers = remember(config.users, roleFilter) {
        config.users
            .filter { roleFilter == null || it.role.name == roleFilter }
            .sortedWith(compareBy<FeishuUserGrant> { it.role.ordinal }.thenBy { it.name })
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!config.accessControlEnabled) {
            InlineBanner(
                text = "当前为群 Webhook 模式，角色权限与管理员私聊通知暂不生效。",
                tone = BadgeTone.WARNING,
                icon = Icons.Outlined.SwapHoriz,
                actionLabel = "切换",
                onAction = openConnections,
            )
        } else if (!NoticePolicy.active(config)) {
            InlineBanner(
                text = "需在「机器人」绑定租户并开启直连后，私聊指令与通知才会生效。",
                tone = BadgeTone.NEUTRAL,
                icon = Icons.Outlined.Hub,
                actionLabel = "去配置",
                onAction = openConnections,
            )
        }

        SegmentedTabSwitcher(
            labels = listOf("用户授权 (${config.users.size})", "通知与发信"),
            selectedIndex = subTab,
            onSelect = { subTab = it },
        )

        if (subTab == 0) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(
                    enabled = !busy && config.accessControlEnabled,
                    onClick = { pickingContact = true },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Outlined.Contacts, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("通讯录选人", maxLines = 1)
                }
                OutlinedButton(
                    enabled = !busy,
                    onClick = { creating = true },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Outlined.PersonAdd, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("手动添加", maxLines = 1)
                }
            }

            if (config.users.size >= 4) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = roleFilter == null,
                        onClick = { roleFilter = null },
                        label = { Text("全部 (${config.users.size})") },
                    )
                    FeishuRole.entries.forEach { role ->
                        val count = config.users.count { it.role == role }
                        FilterChip(
                            selected = roleFilter == role.name,
                            onClick = { roleFilter = role.name },
                            label = { Text("${role.label} ($count)") },
                        )
                    }
                }
            }

            if (sortedUsers.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        Icons.Outlined.ManageAccounts,
                        contentDescription = null,
                        modifier = Modifier.size(44.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (config.users.isEmpty()) "尚未授权任何飞书用户" else "该角色下暂无用户",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (config.users.isEmpty()) "可从组织通讯录选择，或让使用者私聊机器人 /whoami 后手动添加 open_id"
                        else "切换上方筛选查看其他角色用户",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    items(sortedUsers, key = { it.openId }) { user ->
                        UserGrantRow(
                            user = user,
                            busy = busy,
                            onToggleEnabled = { model.saveGrant(user.copy(enabled = it)) },
                            onEdit = { editing = user },
                            onRemove = { removing = user },
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AutomationPanel(model)
            }
        }
    }

    if (showCommandSheet) {
        InfoBottomSheet(title = "角色权限与私聊命令", onDismiss = onDismissCommandSheet) {
            PanelCard {
                PanelHeader("角色范围", Icons.Outlined.AdminPanelSettings)
                Text(
                    "• 管理员：查看全部历史、分页搜索、删除本地副本、控制监听、接收新短信推送与每日心跳，及可选远程发短信。\n" +
                        "• 普通用户：仅可查询最近 15 分钟最新 5 条短信。\n" +
                        "• 限定用户：仅可查询标题或正文正则命中的最近 15 分钟最新 5 条。\n" +
                        "• 所有已授权用户：可执行连通性测试及本人可见范围内重试。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            PanelCard {
                PanelHeader("通用私聊命令", Icons.Outlined.Terminal)
                SelectionContainer {
                    Text(
                        "/help\n/whoami\n/sms [关键词]\n/detail 短信ID [内容页]\n/test\n/retry [短信ID]\n/status",
                        style = MaterialTheme.typography.bodySmall.tabular(),
                    )
                }
            }
            PanelCard {
                PanelHeader("管理员专用命令", Icons.Outlined.Shield)
                SelectionContainer {
                    Text(
                        "/history [页码] [关键词]\n/delete 短信ID\n/monitor on 或 off\n/send 号码 正文\n/sendstatus 任务ID",
                        style = MaterialTheme.typography.bodySmall.tabular(),
                    )
                }
                Text(
                    "/retry 不带 ID 时重查当前可见短信，带 ID 时重发该条可见短信。每次均重新校验角色、时间与正则；标题取正文首行。手机本地控制台供持有人使用，开机后需在前台恢复权限服务。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (pickingContact) {
        DirectoryPicker(model, { pickingContact = false }) { member, origin ->
            selectedContact = member
            contactOrigin = origin
            pickingContact = false
        }
    }

    selectedContact?.let { member ->
        val initial = config.users.singleOrNull { it.openId == member.openId } ?: FeishuUserGrant(member.openId, member.name)
        GrantSheet(
            initial = initial,
            editing = true,
            dismiss = { selectedContact = null; contactOrigin = null },
            save = {
                model.saveGrant(it, contactOrigin)
                selectedContact = null
                contactOrigin = null
            },
        )
    }

    if (creating || editing != null) {
        GrantSheet(
            initial = editing ?: FeishuUserGrant(""),
            editing = !creating,
            dismiss = { creating = false; editing = null },
            save = { model.saveGrant(it); creating = false; editing = null },
        )
    }

    removing?.let { user ->
        AlertDialog(
            onDismissRequest = { removing = null },
            icon = { Icon(Icons.Outlined.PersonRemove, null) },
            title = { Text("撤销用户授权？") },
            text = { Text("${user.name.ifBlank { user.openId }} 将无法继续查询或重试短信。已经发送的飞书消息仍保留。") },
            confirmButton = {
                TextButton(onClick = { model.removeGrant(user.openId); removing = null }) {
                    Text("撤销", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun UserGrantRow(
    user: FeishuUserGrant,
    busy: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    val roleTone = when {
        !user.enabled -> BadgeTone.NEUTRAL
        user.role == FeishuRole.ADMIN -> BadgeTone.PRIMARY
        user.role == FeishuRole.RESTRICTED -> BadgeTone.WARNING
        else -> BadgeTone.POSITIVE
    }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    user.name.ifBlank { "未命名用户" },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (user.enabled) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                StatusPill(
                    text = if (user.enabled) user.role.label else "${user.role.label} · 已停用",
                    tone = roleTone,
                )
                Switch(
                    checked = user.enabled,
                    onCheckedChange = onToggleEnabled,
                    enabled = !busy,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SelectionContainer(Modifier.weight(1f)) {
                    Text(
                        user.openId,
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(enabled = !busy, onClick = onEdit) {
                    Icon(Icons.Outlined.Edit, contentDescription = "编辑用户", modifier = Modifier.size(19.dp))
                }
                IconButton(enabled = !busy, onClick = onRemove) {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = "撤销授权",
                        modifier = Modifier.size(19.dp),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }

            if (user.role == FeishuRole.RESTRICTED) {
                Surface(
                    shape = MaterialTheme.shapes.extraSmall,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth().padding(end = 6.dp, bottom = 2.dp),
                ) {
                    Text(
                        "标题：${user.titlePattern.ifBlank { "未设置" }}  ·  正文：${user.bodyPattern.ifBlank { "未设置" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GrantSheet(
    initial: FeishuUserGrant,
    editing: Boolean,
    dismiss: () -> Unit,
    save: (FeishuUserGrant) -> Unit,
) {
    var draft by remember(initial.openId) { mutableStateOf(initial) }
    var error by remember { mutableStateOf("") }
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
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                if (editing) "编辑飞书用户" else "添加飞书用户",
                style = MaterialTheme.typography.titleLarge,
            )
            Field(
                label = "飞书 open_id",
                value = draft.openId,
                enabled = !editing,
                placeholder = "ou_xxxxxxxx",
            ) { draft = draft.copy(openId = it.trim()) }
            Field(
                label = "备注名称",
                value = draft.name,
                placeholder = "例如：值班同事",
            ) { draft = draft.copy(name = it.take(80)) }

            Text("分配角色", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SegmentedTabSwitcher(
                labels = FeishuRole.entries.map { it.label },
                selectedIndex = FeishuRole.entries.indexOf(draft.role),
                onSelect = { draft = draft.copy(role = FeishuRole.entries[it]) },
            )

            if (draft.role == FeishuRole.RESTRICTED) {
                Field(
                    label = "标题正则（可选）",
                    value = draft.titlePattern,
                    placeholder = "例如：订单|工单",
                ) { draft = draft.copy(titlePattern = it.take(500)) }
                Field(
                    label = "正文正则（可选）",
                    value = draft.bodyPattern,
                    placeholder = "例如：(?i)bank",
                ) { draft = draft.copy(bodyPattern = it.take(500)) }
                Text(
                    "至少填写一项，命中任意一项即允许查看（RE2 语法）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (error.isNotEmpty()) {
                InlineBanner(text = error, tone = BadgeTone.ERROR, icon = Icons.Outlined.ErrorOutline)
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = dismiss, modifier = Modifier.weight(1f)) { Text("取消") }
                Button(
                    onClick = {
                        runCatching { AccessPolicy.validate(draft) }
                            .onSuccess { save(draft) }
                            .onFailure { error = it.message.orEmpty() }
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("保存授权") }
            }
        }
    }
}
