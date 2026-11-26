package io.github.smsbridge.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.smsbridge.sms.ActiveSim

@Composable
internal fun SimPicker(sims: List<ActiveSim>?, selected: Int?, permission: Boolean, busy: Boolean,
    readSims: () -> Unit, selectSim: (Int) -> Unit) {
    Text("监听 SIM", style = MaterialTheme.typography.titleSmall)
    if (selected == null) {
        Text("选择一张 SIM 后即可开启监听。", style = MaterialTheme.typography.bodySmall)
    } else if (sims == null || sims.none { it.subscriptionId == selected }) {
        Text(if (sims == null) "已保存订阅 ID $selected。授权或刷新后可查看卡名。"
            else "所选 SIM 当前未启用（订阅 ID $selected），可重新选择。", style = MaterialTheme.typography.bodySmall)
    }
    if (!permission) {
        Text("授权电话权限后可读取 SIM 列表。", style = MaterialTheme.typography.bodySmall)
    } else if (sims == null) {
        Text("暂未读取到 SIM 列表。", style = MaterialTheme.typography.bodySmall)
    } else if (sims.isEmpty()) {
        Text("系统未报告已启用的 SIM。", style = MaterialTheme.typography.bodySmall)
    } else {
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            sims.forEach { sim ->
                val checked = sim.subscriptionId == selected
                Row(Modifier.fillMaxWidth().selectable(checked, enabled = !busy, role = Role.RadioButton) {
                    if (!checked) selectSim(sim.subscriptionId)
                }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RadioButton(selected = checked, onClick = null, enabled = !busy)
                    Column {
                        Text(sim.label)
                        Text("订阅 ID ${sim.subscriptionId}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
    OutlinedButton(enabled = !busy, onClick = readSims) { Text(if (permission) "刷新 SIM 列表" else "授权读取 SIM 列表") }
}
