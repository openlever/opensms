package io.github.openlever.opensms.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SimCard
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.openlever.opensms.R
import io.github.openlever.opensms.sms.ActiveSim

@Composable
internal fun SimPicker(
    sims: List<ActiveSim>?,
    selected: Int?,
    permission: Boolean,
    busy: Boolean,
    readSims: () -> Unit,
    selectSim: (Int) -> Unit,
) {
    PanelHeader(
        title = stringResource(R.string.label_monitored_sim),
        icon = Icons.Outlined.SimCard,
        trailing = {
            TextButton(
                enabled = !busy,
                onClick = readSims,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 36.dp),
            ) {
                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(if (permission) R.string.action_refresh else R.string.action_grant_read), maxLines = 1)
            }
        },
    )

    if (selected == null && !sims.isNullOrEmpty()) {
        Text(
            stringResource(R.string.sim_pick_prompt),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else if (selected != null && (sims == null || sims.none { it.subscriptionId == selected })) {
        InlineBanner(
            text = stringResource(
                if (sims == null) R.string.sim_saved_unverified else R.string.sim_saved_inactive,
                selected,
            ),
            tone = BadgeTone.WARNING,
        )
    }

    when {
        !permission -> {
            InlineBanner(
                text = stringResource(R.string.sim_need_phone_perm),
                tone = BadgeTone.NEUTRAL,
                actionLabel = stringResource(R.string.action_allow),
                onAction = if (!busy) readSims else null,
            )
        }
        sims == null -> {
            Text(
                stringResource(R.string.sim_list_unread),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        sims.isEmpty() -> {
            Text(
                stringResource(R.string.sim_none_active),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        else -> {
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                sims.forEach { sim ->
                    val checked = sim.subscriptionId == selected
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = if (checked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        else MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .selectable(
                                selected = checked,
                                enabled = !busy,
                                role = Role.RadioButton,
                            ) { if (!checked) selectSim(sim.subscriptionId) },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            RadioButton(selected = checked, onClick = null, enabled = !busy)
                            Text(
                                sim.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (checked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                stringResource(R.string.sim_id_badge, sim.subscriptionId),
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = if (checked) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
