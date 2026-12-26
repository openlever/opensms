package io.github.smsbridge.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.smsbridge.access.*

@Composable
fun DirectoryPicker(
    model: BridgeViewModel,
    dismiss: () -> Unit,
    select: (DirectoryMember, DirectoryIdentity) -> Unit,
) {
    val state by model.directory.collectAsStateWithLifecycle()
    val config by model.settings.collectAsStateWithLifecycle()
    var query by remember(state.path) { mutableStateOf("") }
    var showPermissionHelp by remember { mutableStateOf(false) }

    DisposableEffect(Unit) { model.openDirectory(); onDispose { model.closeDirectory() } }
    val valid = state.identity?.matches(config) == true

    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f)
                .padding(horizontal = 12.dp)
                .imePadding(),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (state.path.isNotEmpty()) {
                        IconButton(enabled = !state.loading && valid, onClick = model::directoryBack) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回上一级")
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            state.path.lastOrNull()?.name?.ifBlank { state.path.last().id } ?: "从组织通讯录选择",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "已加载 ${state.departments.size} 部门 · ${state.members.size} 成员（选择后保存才授权）",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(enabled = !state.loading && valid, onClick = model::refreshDirectory) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "刷新并更新凭证")
                    }
                    IconButton(onClick = { showPermissionHelp = !showPermissionHelp }) {
                        Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = "通讯录权限要求")
                    }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.take(100) },
                    placeholder = { Text("筛选已加载的姓名 / open_id / 部门", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, contentDescription = "清除") }
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())

                if (!valid && state.identity != null) {
                    InlineBanner(text = "应用或租户已变化，请关闭后重新打开通讯录。", tone = BadgeTone.ERROR)
                }
                if (state.error.isNotEmpty()) {
                    InlineBanner(text = state.error, tone = BadgeTone.ERROR, icon = Icons.Outlined.ErrorOutline)
                }
                if (showPermissionHelp) {
                    InlineBanner(
                        text = "需开通 contact:contact.base:readonly、contact:user.base:readonly、contact:department.base:readonly 及数据范围；若仅授权人员未返回列表，请补充 contact:user.employee_id:readonly。无需手机联系人权限。",
                        tone = BadgeTone.NEUTRAL,
                    )
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val departments = state.departments.filter {
                        query.isBlank() || it.name.contains(query, true) || it.id.contains(query, true)
                    }
                    val members = state.members.filter {
                        query.isBlank() || it.name.contains(query, true) || it.openId.contains(query, true)
                    }

                    if (departments.isNotEmpty()) {
                        item {
                            Text(
                                "部门 (${departments.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                            )
                        }
                    }
                    items(departments, key = { "department:${it.id}" }) { department ->
                        Surface(
                            enabled = !state.loading && valid,
                            onClick = { model.enterDirectoryDepartment(department) },
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(Icons.Outlined.Folder, null, tint = MaterialTheme.colorScheme.primary)
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        department.name.ifBlank { "未返回部门名称" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        department.id,
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (state.departmentNext.isNotEmpty()) {
                        item {
                            TextButton(
                                enabled = !state.loading && valid && state.pages < 100 && state.departments.size < 1000,
                                onClick = model::moreDirectoryDepartments,
                            ) { Text("加载更多子部门") }
                        }
                    }

                    if (members.isNotEmpty()) {
                        item {
                            Text(
                                "成员 (${members.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                            )
                        }
                    }
                    items(members, key = { "member:${it.openId}" }) { member ->
                        val configured = config.users.any { it.openId == member.openId }
                        Surface(
                            enabled = !state.loading && valid,
                            onClick = { state.identity?.let { select(member, it) } },
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(Icons.Outlined.Person, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        member.name.ifBlank { "未返回姓名" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        member.openId,
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                StatusPill(
                                    text = if (configured) "已配置" else "选择",
                                    tone = if (configured) BadgeTone.POSITIVE else BadgeTone.PRIMARY,
                                )
                            }
                        }
                    }
                    if (state.memberNext.isNotEmpty()) {
                        item {
                            TextButton(
                                enabled = !state.loading && valid && state.pages < 100 && state.members.size < 1000,
                                onClick = model::moreDirectoryMembers,
                            ) { Text("加载更多成员") }
                        }
                    }
                    if (state.scopeNext.isNotEmpty()) {
                        item {
                            TextButton(
                                enabled = !state.loading && valid && state.pages < 100 && state.members.size < 1000 && state.departments.size < 1000,
                                onClick = model::moreDirectoryScope,
                            ) { Text("加载更多授权范围") }
                        }
                    }
                    if (state.loaded && !state.loading && members.isEmpty() && departments.isEmpty()) {
                        item {
                            InlineBanner(
                                text = if (query.isNotBlank()) "已加载数据中无匹配项，可继续加载或切换部门。"
                                else "此范围暂未返回可选人员或部门。请点击右上角「?」核对通讯录权限，或使用 /whoami 手动添加。",
                                tone = BadgeTone.NEUTRAL,
                            )
                        }
                    }
                    if (state.groups > 0) {
                        item {
                            Text(
                                "范围还包含 ${state.groups} 个用户组，本版不展开用户组。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (state.pages >= 100 || state.members.size >= 1000 || state.departments.size >= 1000) {
                        item {
                            Text(
                                "已达本页加载上限，请缩小到具体部门或使用 /whoami。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                FilledTonalButton(onClick = dismiss, modifier = Modifier.fillMaxWidth()) { Text("关闭") }
            }
        }
    }
}
