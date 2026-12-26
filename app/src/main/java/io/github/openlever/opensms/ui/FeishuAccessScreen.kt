package io.github.openlever.opensms.ui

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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.openlever.opensms.R
import io.github.openlever.opensms.access.*
import io.github.openlever.opensms.notify.NoticePolicy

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
                text = stringResource(R.string.access_banner_webhook_mode),
                tone = BadgeTone.WARNING,
                icon = Icons.Outlined.SwapHoriz,
                actionLabel = stringResource(R.string.action_switch),
                onAction = openConnections,
            )
        } else if (!NoticePolicy.active(config)) {
            InlineBanner(
                text = stringResource(R.string.access_banner_need_link),
                tone = BadgeTone.NEUTRAL,
                icon = Icons.Outlined.Hub,
                actionLabel = stringResource(R.string.action_configure),
                onAction = openConnections,
            )
        }

        SegmentedTabSwitcher(
            labels = listOf(
                stringResource(R.string.access_tab_users, config.users.size),
                stringResource(R.string.access_tab_alerts),
            ),
            selectedIndex = subTab,
            onSelect = { subTab = it },
        )

        if (subTab == 0) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(
                    enabled = !busy && config.accessControlEnabled,
                    onClick = { pickingContact = true },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Outlined.Contacts, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.action_pick_directory),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    enabled = !busy,
                    onClick = { creating = true },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Outlined.PersonAdd, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.action_add_manual),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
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
                        label = { Text(stringResource(R.string.filter_all_count, config.users.size), maxLines = 1) },
                    )
                    FeishuRole.entries.forEach { role ->
                        val count = config.users.count { it.role == role }
                        FilterChip(
                            selected = roleFilter == role.name,
                            onClick = { roleFilter = role.name },
                            label = { Text(stringResource(R.string.filter_role_count, role.localizedLabel(), count), maxLines = 1) },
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
                        stringResource(
                            if (config.users.isEmpty()) R.string.access_empty_title
                            else R.string.access_empty_role_title
                        ),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(
                            if (config.users.isEmpty()) R.string.access_empty_sub
                            else R.string.access_empty_role_sub
                        ),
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
        InfoBottomSheet(title = stringResource(R.string.sheet_commands_title), onDismiss = onDismissCommandSheet) {
            PanelCard {
                PanelHeader(stringResource(R.string.commands_roles_title), Icons.Outlined.AdminPanelSettings)
                Text(
                    stringResource(R.string.commands_roles_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            PanelCard {
                PanelHeader(stringResource(R.string.commands_general_title), Icons.Outlined.Terminal)
                SelectionContainer {
                    Text(
                        stringResource(R.string.commands_general_body),
                        style = MaterialTheme.typography.bodySmall.tabular(),
                    )
                }
            }
            PanelCard {
                PanelHeader(stringResource(R.string.commands_admin_title), Icons.Outlined.Shield)
                SelectionContainer {
                    Text(
                        stringResource(R.string.commands_admin_body),
                        style = MaterialTheme.typography.bodySmall.tabular(),
                    )
                }
                Text(
                    stringResource(R.string.commands_footnote),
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
            title = { Text(stringResource(R.string.dialog_revoke_title)) },
            text = { Text(stringResource(R.string.dialog_revoke_text, user.name.ifBlank { user.openId })) },
            confirmButton = {
                TextButton(onClick = { model.removeGrant(user.openId); removing = null }) {
                    Text(stringResource(R.string.action_revoke), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { removing = null }) { Text(stringResource(R.string.action_cancel)) }
            },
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
    val roleLabel = user.role.localizedLabel()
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
                    user.name.ifBlank { stringResource(R.string.user_unnamed) },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (user.enabled) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                StatusPill(
                    text = if (user.enabled) roleLabel else stringResource(R.string.role_disabled_suffix, roleLabel),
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
                    Icon(
                        Icons.Outlined.Edit,
                        contentDescription = stringResource(R.string.cd_edit_user),
                        modifier = Modifier.size(19.dp),
                    )
                }
                IconButton(enabled = !busy, onClick = onRemove) {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = stringResource(R.string.cd_revoke_user),
                        modifier = Modifier.size(19.dp),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }

            if (user.role == FeishuRole.RESTRICTED) {
                val notSet = stringResource(R.string.value_not_set)
                Surface(
                    shape = MaterialTheme.shapes.extraSmall,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth().padding(end = 6.dp, bottom = 2.dp),
                ) {
                    Text(
                        stringResource(
                            R.string.user_regex_summary,
                            user.titlePattern.ifBlank { notSet },
                            user.bodyPattern.ifBlank { notSet },
                        ),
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
    val context = LocalContext.current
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
                stringResource(if (editing) R.string.sheet_edit_user else R.string.sheet_add_user),
                style = MaterialTheme.typography.titleLarge,
            )
            Field(
                label = stringResource(R.string.field_open_id),
                value = draft.openId,
                enabled = !editing,
                placeholder = stringResource(R.string.placeholder_open_id),
            ) { draft = draft.copy(openId = it.trim()) }
            Field(
                label = stringResource(R.string.field_display_name),
                value = draft.name,
                placeholder = stringResource(R.string.placeholder_display_name),
            ) { draft = draft.copy(name = it.take(80)) }

            Text(
                stringResource(R.string.label_assign_role),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SegmentedTabSwitcher(
                labels = FeishuRole.entries.map { it.localizedLabel() },
                selectedIndex = FeishuRole.entries.indexOf(draft.role),
                onSelect = { draft = draft.copy(role = FeishuRole.entries[it]) },
            )

            if (draft.role == FeishuRole.RESTRICTED) {
                Field(
                    label = stringResource(R.string.field_title_regex),
                    value = draft.titlePattern,
                    placeholder = stringResource(R.string.placeholder_title_regex),
                ) { draft = draft.copy(titlePattern = it.take(500)) }
                Field(
                    label = stringResource(R.string.field_body_regex),
                    value = draft.bodyPattern,
                    placeholder = stringResource(R.string.placeholder_body_regex),
                ) { draft = draft.copy(bodyPattern = it.take(500)) }
                Text(
                    stringResource(R.string.hint_restricted_regex),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (error.isNotEmpty()) {
                InlineBanner(text = error, tone = BadgeTone.ERROR, icon = Icons.Outlined.ErrorOutline)
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = dismiss, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Button(
                    onClick = {
                        runCatching { AccessPolicy.validate(draft) }
                            .onSuccess { save(draft) }
                            .onFailure { error = localizeBackendMessage(context, it.message) }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.action_save_grant), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
