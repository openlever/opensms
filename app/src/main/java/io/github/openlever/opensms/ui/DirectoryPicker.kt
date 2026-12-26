package io.github.openlever.opensms.ui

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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.openlever.opensms.R
import io.github.openlever.opensms.access.*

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
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = stringResource(R.string.cd_directory_back),
                            )
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            state.path.lastOrNull()?.name?.ifBlank { state.path.last().id }
                                ?: stringResource(R.string.directory_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            stringResource(R.string.directory_loaded_summary, state.departments.size, state.members.size),
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(enabled = !state.loading && valid, onClick = model::refreshDirectory) {
                        Icon(
                            Icons.Outlined.Refresh,
                            contentDescription = stringResource(R.string.cd_directory_refresh),
                        )
                    }
                    IconButton(onClick = { showPermissionHelp = !showPermissionHelp }) {
                        Icon(
                            Icons.AutoMirrored.Outlined.HelpOutline,
                            contentDescription = stringResource(R.string.cd_directory_help),
                        )
                    }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.take(100) },
                    placeholder = {
                        Text(
                            stringResource(R.string.directory_search_hint),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.cd_clear))
                            }
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())

                if (!valid && state.identity != null) {
                    InlineBanner(text = stringResource(R.string.directory_identity_changed), tone = BadgeTone.ERROR)
                }
                if (state.error.isNotEmpty()) {
                    InlineBanner(text = state.error, tone = BadgeTone.ERROR, icon = Icons.Outlined.ErrorOutline)
                }
                if (showPermissionHelp) {
                    InlineBanner(
                        text = stringResource(R.string.directory_help_text),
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
                                stringResource(R.string.directory_section_depts, departments.size),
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
                                        department.name.ifBlank { stringResource(R.string.directory_unnamed_dept) },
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
                            ) { Text(stringResource(R.string.action_load_more_depts)) }
                        }
                    }

                    if (members.isNotEmpty()) {
                        item {
                            Text(
                                stringResource(R.string.directory_section_members, members.size),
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
                                        member.name.ifBlank { stringResource(R.string.directory_unnamed_member) },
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
                                    text = stringResource(if (configured) R.string.status_configured else R.string.action_select),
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
                            ) { Text(stringResource(R.string.action_load_more_members)) }
                        }
                    }
                    if (state.scopeNext.isNotEmpty()) {
                        item {
                            TextButton(
                                enabled = !state.loading && valid && state.pages < 100 && state.members.size < 1000 && state.departments.size < 1000,
                                onClick = model::moreDirectoryScope,
                            ) { Text(stringResource(R.string.action_load_more_scope)) }
                        }
                    }
                    if (state.loaded && !state.loading && members.isEmpty() && departments.isEmpty()) {
                        item {
                            InlineBanner(
                                text = stringResource(
                                    if (query.isNotBlank()) R.string.directory_no_matches
                                    else R.string.directory_empty_scope
                                ),
                                tone = BadgeTone.NEUTRAL,
                            )
                        }
                    }
                    if (state.groups > 0) {
                        item {
                            Text(
                                stringResource(R.string.directory_groups_note, state.groups),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (state.pages >= 100 || state.members.size >= 1000 || state.departments.size >= 1000) {
                        item {
                            Text(
                                stringResource(R.string.directory_limit_note),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                FilledTonalButton(onClick = dismiss, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.action_close))
                }
            }
        }
    }
}
