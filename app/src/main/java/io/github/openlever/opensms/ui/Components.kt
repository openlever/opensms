package io.github.openlever.opensms.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.openlever.opensms.R
import io.github.openlever.opensms.access.FeishuRole
import io.github.openlever.opensms.core.ConnectionMode
import io.github.openlever.opensms.data.DeliveryState

internal enum class BadgeTone { POSITIVE, WARNING, ERROR, NEUTRAL, PRIMARY }

@Composable
internal fun ConnectionMode.localizedLabel(): String = when (this) {
    ConnectionMode.APP_LONG_CONNECTION -> stringResource(R.string.mode_app_long_connection)
    ConnectionMode.GROUP_WEBHOOK -> stringResource(R.string.mode_group_webhook)
}

internal fun ConnectionMode.localizedLabel(context: Context): String = when (this) {
    ConnectionMode.APP_LONG_CONNECTION -> context.getString(R.string.mode_app_long_connection)
    ConnectionMode.GROUP_WEBHOOK -> context.getString(R.string.mode_group_webhook)
}

@Composable
internal fun FeishuRole.localizedLabel(): String = when (this) {
    FeishuRole.ADMIN -> stringResource(R.string.role_admin)
    FeishuRole.NORMAL -> stringResource(R.string.role_normal)
    FeishuRole.RESTRICTED -> stringResource(R.string.role_restricted)
}

private val RETRY_STATE_REGEX = Regex("^直连暂不可用，(\\d+)秒后重试；.*$")
private val FEISHU_INVALID_HTTP_REGEX = Regex("^飞书返回无效响应，HTTP (\\d+)$")
private val FEISHU_API_ERROR_REGEX = Regex("^飞书接口 HTTP (\\d+) / code (-?\\d+)，请检查应用凭据、权限与发布状态$")
private val WEBHOOK_HTTP_REGEX = Regex("^HTTP (\\d+)：请检查网络与机器人配置$")
private val WEBHOOK_RATE_LIMIT_REGEX = Regex("^机器人限流（(\\d+)），稍后重试$")
private val WEBHOOK_REJECTED_REGEX = Regex("^飞书拒绝请求（(-?\\d+)），请检查机器人配置$")

@Composable
internal fun localizeBridgeState(raw: String): String {
    if (raw.isBlank()) return stringResource(R.string.bridge_state_idle)
    RETRY_STATE_REGEX.matchEntire(raw)?.let { match ->
        return stringResource(R.string.bridge_state_retrying, match.groupValues[1])
    }
    return when (raw) {
        "服务未运行；点击开启或恢复连接" -> stringResource(R.string.bridge_state_idle)
        "直连已停止，请在应用内恢复连接" -> stringResource(R.string.bridge_state_stopped)
        "正在连接飞书…" -> stringResource(R.string.bridge_state_connecting)
        "飞书已直连；先私聊 /whoami，再绑定租户与添加用户" -> stringResource(R.string.bridge_state_connected_unbound)
        "飞书已直连，等待私聊命令" -> stringResource(R.string.bridge_state_connected)
        "命令队列暂不可用，稍后自动重试" -> stringResource(R.string.bridge_state_queue_retry)
        else -> raw
    }
}

@Composable
internal fun localizeBridgeStateShort(raw: String): String {
    if (raw.isBlank()) return stringResource(R.string.bridge_state_idle_short)
    RETRY_STATE_REGEX.matchEntire(raw)?.let { match ->
        return stringResource(R.string.bridge_state_retrying_short, match.groupValues[1])
    }
    return when (raw) {
        "服务未运行；点击开启或恢复连接" -> stringResource(R.string.bridge_state_idle_short)
        "直连已停止，请在应用内恢复连接" -> stringResource(R.string.bridge_state_stopped_short)
        "正在连接飞书…" -> stringResource(R.string.bridge_state_connecting_short)
        "飞书已直连；先私聊 /whoami，再绑定租户与添加用户",
        "飞书已直连，等待私聊命令" -> stringResource(R.string.bridge_state_connected_short)
        "命令队列暂不可用，稍后自动重试" -> stringResource(R.string.bridge_state_queue_retry_short)
        else -> raw.substringBefore('；').substringBefore(';')
    }
}

internal fun localizeBackendMessage(context: Context, message: String?): String {
    val raw = message?.trim().orEmpty()
    if (raw.isEmpty()) return context.getString(R.string.err_action_failed)
    FEISHU_INVALID_HTTP_REGEX.matchEntire(raw)?.let {
        return context.getString(R.string.err_feishu_invalid_http_response, it.groupValues[1])
    }
    FEISHU_API_ERROR_REGEX.matchEntire(raw)?.let {
        return context.getString(R.string.err_feishu_api_error, it.groupValues[1], it.groupValues[2])
    }
    WEBHOOK_HTTP_REGEX.matchEntire(raw)?.let {
        return context.getString(R.string.err_webhook_http, it.groupValues[1])
    }
    WEBHOOK_RATE_LIMIT_REGEX.matchEntire(raw)?.let {
        return context.getString(R.string.err_webhook_rate_limited, it.groupValues[1])
    }
    WEBHOOK_REJECTED_REGEX.matchEntire(raw)?.let {
        return context.getString(R.string.err_webhook_rejected, it.groupValues[1])
    }
    return when (raw) {
        "请输入当前飞书应用下的有效 open_id（ou_ 开头）" -> context.getString(R.string.err_invalid_open_id)
        "备注名称最多 80 字" -> context.getString(R.string.err_grant_name_too_long)
        "限定用户至少需要一条标题或正文正则" -> context.getString(R.string.err_restricted_needs_regex)
        "每条正则最多 500 字" -> context.getString(R.string.err_regex_too_long)
        "正则无效；使用 RE2 语法，不支持环视和回溯引用" -> context.getString(R.string.err_invalid_regex)
        "请输入有效的飞书 App ID" -> context.getString(R.string.err_invalid_app_id)
        "请输入有效的飞书 App Secret（至少16位，不含空格）" -> context.getString(R.string.err_invalid_app_secret)
        "tenant_key 格式无效；首次获取身份时可留空" -> context.getString(R.string.err_invalid_tenant_key)
        "应用鉴权及长连接地址获取成功。开启直连后，先私聊 /whoami；已授权用户发送 /test 验证完整链路。" -> context.getString(R.string.notice_bridge_test_ok)
        "设置无法解密，请先恢复有效配置" -> context.getString(R.string.err_settings_corrupt)
        "请先恢复有效配置，再切换连接方式" -> context.getString(R.string.err_restore_before_switch)
        "无法保存设置" -> context.getString(R.string.err_save_settings_failed)
        "心跳时间格式应为 HH:mm，例如09:00" -> context.getString(R.string.err_invalid_heartbeat_time)
        "请先保存有效应用凭据并绑定 tenant_key" -> context.getString(R.string.err_directory_needs_tenant)
        "部门 ID 无效" -> context.getString(R.string.err_directory_invalid_dept)
        "通讯录分页参数无效" -> context.getString(R.string.err_directory_invalid_cursor)
        "通讯录范围响应超出分页大小",
        "通讯录响应超出分页大小" -> context.getString(R.string.err_directory_page_limit)
        "通讯录分页响应不完整，请刷新重试" -> context.getString(R.string.err_directory_incomplete_page)
        "飞书长连接地址无效" -> context.getString(R.string.err_feishu_invalid_ws_url)
        "飞书未返回服务ID" -> context.getString(R.string.err_feishu_missing_service_id)
        "飞书访问凭证无效" -> context.getString(R.string.err_feishu_invalid_token)
        "飞书响应为空" -> context.getString(R.string.err_feishu_empty_response)
        "飞书响应过大" -> context.getString(R.string.err_feishu_response_too_large)
        "机器人地址无效" -> context.getString(R.string.err_webhook_invalid)
        "服务器响应为空" -> context.getString(R.string.err_server_empty_response)
        "服务器响应过大" -> context.getString(R.string.err_server_response_too_large)
        "网络连接失败或超时，等待重试" -> context.getString(R.string.err_network_retry)
        "无法识别飞书响应" -> context.getString(R.string.err_feishu_unrecognized_response)
        "飞书响应不是有效 JSON" -> context.getString(R.string.err_feishu_invalid_json)
        "签名校验失败：检查密钥和设备时间（19021）" -> context.getString(R.string.err_webhook_sign_failed)
        "机器人 IP 白名单拒绝（19022）" -> context.getString(R.string.err_webhook_ip_denied)
        "消息未包含机器人要求的关键词（19024）" -> context.getString(R.string.err_webhook_keyword_missing)
        else -> raw
    }
}

@Composable
internal fun PanelCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

@Composable
internal fun PanelHeader(
    title: String,
    icon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        trailing?.invoke()
    }
}

@Composable
internal fun CompactDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
    )
}

@Composable
internal fun Field(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    enabled: Boolean = true,
    isError: Boolean = false,
    supportingText: String? = null,
    change: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = change,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        singleLine = true,
        isError = isError,
        shape = MaterialTheme.shapes.small,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        placeholder = placeholder?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        supportingText = supportingText?.let { { Text(it, style = MaterialTheme.typography.labelSmall) } },
    )
}

@Composable
internal fun SecretField(
    label: String,
    value: String,
    visible: Boolean,
    onToggleVisible: () -> Unit,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    supportingText: String? = null,
    change: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = change,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        isError = isError,
        shape = MaterialTheme.shapes.small,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        supportingText = supportingText?.let { { Text(it, style = MaterialTheme.typography.labelSmall) } },
        trailingIcon = {
            IconButton(onClick = onToggleVisible) {
                Icon(
                    if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = stringResource(if (visible) R.string.cd_hide_secret else R.string.cd_show_secret),
                )
            }
        },
    )
}

@Composable
internal fun CompactToggleRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(MaterialTheme.shapes.small)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
internal fun StatusPill(
    text: String,
    tone: BadgeTone,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val statusColors = LocalBridgeStatusColors.current
    val (bg, fg) = when (tone) {
        BadgeTone.POSITIVE -> statusColors.positiveContainer to statusColors.onPositiveContainer
        BadgeTone.WARNING -> statusColors.warningContainer to statusColors.onWarningContainer
        BadgeTone.ERROR -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        BadgeTone.PRIMARY -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        BadgeTone.NEUTRAL -> statusColors.neutralContainer to statusColors.onNeutralContainer
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = bg,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(13.dp), tint = fg)
            }
            Text(
                text,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun DeliveryBadge(state: String) {
    val (labelRes, tone, icon) = when (state) {
        DeliveryState.SENT -> Triple(R.string.delivery_sent, BadgeTone.POSITIVE, Icons.Outlined.CheckCircle)
        DeliveryState.PENDING -> Triple(R.string.delivery_pending, BadgeTone.WARNING, Icons.Outlined.Schedule)
        DeliveryState.SENDING -> Triple(R.string.delivery_sending, BadgeTone.PRIMARY, Icons.Outlined.Sync)
        DeliveryState.FAILED -> Triple(R.string.delivery_failed, BadgeTone.ERROR, Icons.Outlined.ErrorOutline)
        DeliveryState.FILTERED -> Triple(R.string.delivery_filtered, BadgeTone.NEUTRAL, Icons.Outlined.FilterAlt)
        else -> Triple(R.string.delivery_archived, BadgeTone.NEUTRAL, Icons.Outlined.Inventory2)
    }
    StatusPill(text = stringResource(labelRes), tone = tone, icon = icon)
}

@Composable
internal fun StatusActionRow(
    label: String,
    value: String,
    tone: BadgeTone,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
) {
    val rowModifier = if (onClick != null) {
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 44.dp)
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp)
    } else {
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 36.dp)
            .padding(horizontal = 4.dp, vertical = 4.dp)
    }
    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        StatusPill(text = value, tone = tone)
        if (onClick != null) {
            Icon(
                Icons.Outlined.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun InlineBanner(
    text: String,
    modifier: Modifier = Modifier,
    tone: BadgeTone = BadgeTone.NEUTRAL,
    icon: ImageVector = Icons.Outlined.Info,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val statusColors = LocalBridgeStatusColors.current
    val (bg, fg) = when (tone) {
        BadgeTone.POSITIVE -> statusColors.positiveContainer to statusColors.onPositiveContainer
        BadgeTone.WARNING -> statusColors.warningContainer to statusColors.onWarningContainer
        BadgeTone.ERROR -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        BadgeTone.PRIMARY -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        BadgeTone.NEUTRAL -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
    }
    val surfaceModifier = if (onAction != null && actionLabel == null) {
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClick = onAction)
    } else {
        modifier.fillMaxWidth()
    }
    Surface(
        modifier = surfaceModifier,
        shape = MaterialTheme.shapes.small,
        color = bg,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = fg)
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = fg,
                modifier = Modifier.weight(1f),
            )
            if (actionLabel != null && onAction != null) {
                TextButton(
                    onClick = onAction,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 36.dp),
                ) {
                    Text(actionLabel, color = fg, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            } else if (onAction != null) {
                Icon(Icons.Outlined.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp), tint = fg)
            }
        }
    }
}

@Composable
internal fun Notice(text: String, error: Boolean = false) {
    InlineBanner(
        text = text,
        tone = if (error) BadgeTone.ERROR else BadgeTone.NEUTRAL,
        icon = if (error) Icons.Outlined.ErrorOutline else Icons.Outlined.Info,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SegmentedTabSwitcher(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        labels.forEachIndexed { index, label ->
            SegmentedButton(
                selected = selectedIndex == index,
                onClick = { onSelect(index) },
                enabled = enabled,
                shape = SegmentedButtonDefaults.itemShape(index = index, count = labels.size),
                icon = {},
            ) {
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InfoBottomSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done)) }
            }
            content()
        }
    }
}
