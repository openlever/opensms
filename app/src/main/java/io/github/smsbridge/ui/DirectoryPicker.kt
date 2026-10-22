package io.github.smsbridge.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.smsbridge.access.*

@Composable
fun DirectoryPicker(model: BridgeViewModel, dismiss: () -> Unit, select: (DirectoryMember, DirectoryIdentity) -> Unit) {
    val state by model.directory.collectAsStateWithLifecycle()
    val config by model.settings.collectAsStateWithLifecycle()
    var query by remember(state.path) { mutableStateOf("") }
    DisposableEffect(Unit) { model.openDirectory(); onDispose { model.closeDirectory() } }
    val valid = state.identity?.matches(config) == true
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().fillMaxHeight(0.92f).padding(horizontal = 12.dp).imePadding(), shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("从组织通讯录选择", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("${state.path.lastOrNull()?.name?.ifBlank { state.path.last().id } ?: "应用授权范围"} · ${state.members.size} 位已加载成员",
                    style = MaterialTheme.typography.bodySmall)
                Text("只显示本应用有权读取的部门与人员。选择后还需保存角色，不会自动授权。", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(query, { query = it.take(100) }, label = { Text("筛选已加载的姓名 / open_id / 部门") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.path.isNotEmpty()) OutlinedButton(enabled = !state.loading && valid, onClick = model::directoryBack) { Text("上一级") }
                    TextButton(enabled = !state.loading && valid, onClick = model::refreshDirectory) { Text("刷新并更新凭证") }
                }
                if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (!valid && state.identity != null) Text("应用或租户已变化，请关闭后重新打开通讯录。", color = MaterialTheme.colorScheme.error)
                if (state.error.isNotEmpty()) Text(state.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val departments = state.departments.filter { query.isBlank() || it.name.contains(query, true) || it.id.contains(query, true) }
                    val members = state.members.filter { query.isBlank() || it.name.contains(query, true) || it.openId.contains(query, true) }
                    if (departments.isNotEmpty()) item { Text("部门", fontWeight = FontWeight.SemiBold) }
                    items(departments, key = { "department:${it.id}" }) { department ->
                        OutlinedCard(enabled = !state.loading && valid, onClick = { model.enterDirectoryDepartment(department) }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                Text(department.name.ifBlank { "未返回部门名称" }, fontWeight = FontWeight.Medium)
                                Text(department.id, style = MaterialTheme.typography.bodySmall)
                                Text("进入部门", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    if (state.departmentNext.isNotEmpty()) item {
                        TextButton(enabled = !state.loading && valid && state.pages < 100 && state.departments.size < 1000, onClick = model::moreDirectoryDepartments) { Text("加载更多子部门") }
                    }
                    if (members.isNotEmpty()) item { Text("成员", fontWeight = FontWeight.SemiBold) }
                    items(members, key = { "member:${it.openId}" }) { member ->
                        OutlinedCard(enabled = !state.loading && valid, onClick = { state.identity?.let { select(member, it) } }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                Text(member.name.ifBlank { "未返回姓名" }, fontWeight = FontWeight.Medium)
                                Text(member.openId, style = MaterialTheme.typography.bodySmall)
                                Text(if (config.users.any { it.openId == member.openId }) "已配置角色 · 点击编辑" else "选择并分配角色", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    if (state.memberNext.isNotEmpty()) item {
                        TextButton(enabled = !state.loading && valid && state.pages < 100 && state.members.size < 1000, onClick = model::moreDirectoryMembers) { Text("加载更多成员") }
                    }
                    if (state.scopeNext.isNotEmpty()) item {
                        TextButton(enabled = !state.loading && valid && state.pages < 100 && state.members.size < 1000 && state.departments.size < 1000, onClick = model::moreDirectoryScope) { Text("加载更多授权范围") }
                    }
                    if (state.loaded && !state.loading && members.isEmpty() && departments.isEmpty()) item {
                        Text(if (query.isNotBlank()) "已加载数据中无匹配项；可继续加载或切换部门。" else "此范围暂未返回可选人员或部门。请检查通讯录数据权限，也可使用 /whoami 手动添加。", style = MaterialTheme.typography.bodySmall)
                    }
                    if (state.groups > 0) item { Text("范围还包含 ${state.groups} 个用户组，本版不展开用户组；可配置部门/人员范围或使用 /whoami。", style = MaterialTheme.typography.bodySmall) }
                    if (state.pages >= 100 || state.members.size >= 1000 || state.departments.size >= 1000) item { Text("已达本页加载上限，请缩小到具体部门或使用 /whoami。", style = MaterialTheme.typography.bodySmall) }
                    item { Text("需开通：contact:contact.base:readonly、contact:user.base:readonly、contact:department.base:readonly，并审批通讯录数据权限范围。仅授权人员却未返回列表时，按平台字段控制补充 contact:user.employee_id:readonly。无需手机联系人权限。", style = MaterialTheme.typography.bodySmall) }
                }
                TextButton(onClick = dismiss, modifier = Modifier.fillMaxWidth()) { Text("关闭") }
            }
        }
    }
}
