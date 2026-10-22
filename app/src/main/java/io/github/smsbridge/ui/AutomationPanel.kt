package io.github.smsbridge.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.smsbridge.notify.NoticePolicy
import java.time.LocalTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AutomationPanel(model: BridgeViewModel) {
    val config by model.settings.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val summary by model.noticeSummary.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var editingTime by remember { mutableStateOf(false) }
    var enableSending by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> model.setRemoteSmsEnabled(granted) }
    AccessCard("管理员自动通知") {
        Text("新短信仅通知已启用的管理员。历史导入不推送；普通与限定用户仍通过私聊查询。", style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("新短信通知管理员", Modifier.weight(1f))
            Switch(config.notifyAdmins, { model.saveAutomation(it, config.heartbeatEnabled, config.heartbeatTime) }, enabled = !busy)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("每日心跳汇报", Modifier.weight(1f))
            Switch(config.heartbeatEnabled, { model.saveAutomation(config.notifyAdmins, it, config.heartbeatTime) }, enabled = !busy)
        }
        OutlinedButton(enabled = !busy, onClick = { editingTime = true }) { Text("汇报时间：${config.heartbeatTime}") }
        Text("采用手机本地时间；省电或断网可能延后，恢复后补报当天一次。心跳不包含短信正文。", style = MaterialTheme.typography.bodySmall)
        Text("通知队列：待处理${summary.pending} · 已发送${summary.sent} · 失败${summary.failed}", style = MaterialTheme.typography.bodySmall)
        if (NoticePolicy.administrators(config).isEmpty()) Text("尚无已启用管理员，请先分配角色。", color = MaterialTheme.colorScheme.error)
        if (!NoticePolicy.active(config)) Text("需选择长连接、绑定租户并开启直连后生效。", style = MaterialTheme.typography.bodySmall)
    }
    AccessCard("管理员发送手机短信") {
        Text("由手机SIM发送，可能产生运营商费用。仅当前管理员可创建并确认任务；需系统默认发短信SIM及SEND_SMS权限。", style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (config.remoteSmsEnabled) "已允许管理员发短信" else "管理员发短信已关闭", Modifier.weight(1f))
            Switch(config.remoteSmsEnabled, { if (it) enableSending = true else model.setRemoteSmsEnabled(false) }, enabled = !busy && config.accessControlEnabled)
        }
        Text("/send 号码 正文 → /confirm 确认码\n/cancel 确认码 · /sendstatus 确认码\n确认两分钟内有效，失败或结果不确定时不会自动重发。", style = MaterialTheme.typography.bodySmall)
    }
    if (editingTime) {
        val initial = runCatching { NoticePolicy.time(config.heartbeatTime) }.getOrDefault(LocalTime.of(9, 0))
        val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour = true)
        AlertDialog(onDismissRequest = { editingTime = false }, title = { Text("每日心跳时间") }, text = { TimeInput(state) },
            confirmButton = { TextButton(onClick = {
                model.saveAutomation(config.notifyAdmins, config.heartbeatEnabled, "%02d:%02d".format(java.util.Locale.ROOT, state.hour, state.minute))
                editingTime = false
            }) { Text("保存") } }, dismissButton = { TextButton(onClick = { editingTime = false }) { Text("取消") } })
    }
    if (enableSending) AlertDialog(onDismissRequest = { enableSending = false }, title = { Text("允许管理员发送手机短信？") },
        text = { Text("所有已启用管理员将可通过私聊命令创建发送预览，并用两分钟内有效的确认码提交。短信经系统默认SIM发送，可能产生运营商费用。接下来将请求手机发送短信权限。") },
        confirmButton = { TextButton(onClick = {
            enableSending = false
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) model.setRemoteSmsEnabled(true)
            else permission.launch(Manifest.permission.SEND_SMS)
        }) { Text("同意并授权") } }, dismissButton = { TextButton(onClick = { enableSending = false }) { Text("取消") } })
}
