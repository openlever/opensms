package io.github.smsbridge.ui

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.smsbridge.notify.NoticePolicy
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
        PanelHeader("管理员自动通知", Icons.Outlined.NotificationsActive)
        CompactToggleRow(
            title = "新短信通知管理员",
            subtitle = "仅推送已启用管理员，历史导入不推送",
            checked = config.notifyAdmins,
            enabled = !busy,
            onCheckedChange = { model.saveAutomation(it, config.heartbeatEnabled, config.heartbeatTime) },
        )
        CompactDivider()
        CompactToggleRow(
            title = "每日心跳汇报",
            subtitle = "本地时间发送，不含正文，断网恢复当天补报",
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
            Text("每日汇报时间", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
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
                    "通知队列",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "待处理 ${summary.pending} · 已发送 ${summary.sent} · 失败 ${summary.failed}",
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    fontWeight = FontWeight.Medium,
                    color = if (summary.failed > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        if (NoticePolicy.administrators(config).isEmpty()) {
            InlineBanner(
                text = "尚无已启用管理员，请在「用户授权」中分配角色。",
                tone = BadgeTone.ERROR,
                icon = Icons.Outlined.WarningAmber,
            )
        }
    }

    PanelCard(contentPadding = PaddingValues(12.dp)) {
        PanelHeader("管理员发送手机短信", Icons.AutoMirrored.Outlined.SendToMobile)
        CompactToggleRow(
            title = if (config.remoteSmsEnabled) "已允许管理员远程发短信" else "管理员远程发短信已关闭",
            subtitle = "使用默认发信 SIM 与 SEND_SMS 权限，可能产生费用",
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
                    "/send 号码 正文  ·  /sendstatus 任务ID",
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    "私聊直接提交并返回任务 ID，失败或结果不确定不自动重发。",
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
            title = { Text("每日心跳时间") },
            text = { TimeInput(state) },
            confirmButton = {
                TextButton(onClick = {
                    model.saveAutomation(
                        config.notifyAdmins,
                        config.heartbeatEnabled,
                        "%02d:%02d".format(Locale.ROOT, state.hour, state.minute),
                    )
                    editingTime = false
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { editingTime = false }) { Text("取消") } },
        )
    }
}
