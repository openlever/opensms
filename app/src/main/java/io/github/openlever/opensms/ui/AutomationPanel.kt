package io.github.openlever.opensms.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.SendToMobile
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.openlever.opensms.R
import io.github.openlever.opensms.notify.NoticePolicy
import java.time.LocalTime
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AutomationPanel(model: BridgeViewModel) {
    val config by model.settings.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val summary by model.noticeSummary.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var editingTime by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        model.setRemoteSmsEnabled(granted)
    }

    PanelCard(contentPadding = PaddingValues(12.dp)) {
        PanelHeader(stringResource(R.string.automation_admin_alerts_title), Icons.Outlined.NotificationsActive)
        CompactToggleRow(
            title = stringResource(R.string.automation_notify_sms_title),
            subtitle = stringResource(R.string.automation_notify_sms_sub),
            checked = config.notifyAdmins,
            enabled = !busy,
            onCheckedChange = { model.saveAutomation(it, config.heartbeatEnabled, config.heartbeatTime) },
        )
        CompactDivider()
        CompactToggleRow(
            title = stringResource(R.string.automation_heartbeat_title),
            subtitle = stringResource(R.string.automation_heartbeat_sub),
            checked = config.heartbeatEnabled,
            enabled = !busy,
            onCheckedChange = { model.saveAutomation(config.notifyAdmins, it, config.heartbeatTime) },
        )
        CompactDivider()
        Row(
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                stringResource(R.string.automation_heartbeat_time_label),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(
                enabled = !busy,
                onClick = { editingTime = true },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Icon(Icons.Outlined.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(config.heartbeatTime, style = MaterialTheme.typography.labelLarge.tabular())
            }
        }

        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    stringResource(R.string.automation_queue_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.automation_queue_counts, summary.pending, summary.sent, summary.failed),
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    fontWeight = FontWeight.Medium,
                    color = if (summary.failed > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        if (NoticePolicy.administrators(config).isEmpty()) {
            InlineBanner(
                text = stringResource(R.string.automation_no_admin_banner),
                tone = BadgeTone.ERROR,
                icon = Icons.Outlined.WarningAmber,
            )
        }
    }

    PanelCard(contentPadding = PaddingValues(12.dp)) {
        PanelHeader(stringResource(R.string.automation_remote_sms_title), Icons.AutoMirrored.Outlined.SendToMobile)
        CompactToggleRow(
            title = stringResource(
                if (config.remoteSmsEnabled) R.string.automation_remote_sms_on
                else R.string.automation_remote_sms_off
            ),
            subtitle = stringResource(R.string.automation_remote_sms_sub),
            checked = config.remoteSmsEnabled,
            enabled = !busy && config.accessControlEnabled,
            onCheckedChange = {
                if (!it) model.setRemoteSmsEnabled(false)
                else if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) {
                    model.setRemoteSmsEnabled(true)
                } else {
                    permission.launch(Manifest.permission.SEND_SMS)
                }
            },
        )
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    stringResource(R.string.automation_remote_sms_cmd),
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    stringResource(R.string.automation_remote_sms_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (editingTime) {
        val initial = runCatching { NoticePolicy.time(config.heartbeatTime) }.getOrDefault(LocalTime.of(9, 0))
        val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { editingTime = false },
            title = { Text(stringResource(R.string.dialog_heartbeat_time_title)) },
            text = { TimeInput(state) },
            confirmButton = {
                TextButton(onClick = {
                    model.saveAutomation(
                        config.notifyAdmins,
                        config.heartbeatEnabled,
                        "%02d:%02d".format(Locale.ROOT, state.hour, state.minute),
                    )
                    editingTime = false
                }) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { editingTime = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}
