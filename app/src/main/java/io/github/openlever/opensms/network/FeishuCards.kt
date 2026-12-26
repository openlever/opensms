package io.github.openlever.opensms.network

import io.github.openlever.opensms.core.BotLanguage
import io.github.openlever.opensms.core.RelayRules
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** All external text stays plain_text, including SMS that contains card markup or @ syntax. */
object FeishuCards {
    fun card(text: String, language: BotLanguage = BotLanguage.ZH): JSONObject {
        val en = language == BotLanguage.EN
        val lines = text.split('\n', limit = 2)
        val heading = lines.first().ifBlank { if (en) "OpenSMS Message" else "OpenSMS 消息" }.take(120)
        val lower = heading.lowercase(Locale.ROOT)
        val color = when {
            heading.contains("失败") || heading.contains("权限不足") ||
                lower.contains("failed") || lower.contains("permission denied") ||
                lower.contains("unauthorized") || lower.contains("error") -> "red"
            heading.contains("确认") || lower.contains("confirm") -> "orange"
            heading.contains("成功") || heading.contains("心跳") ||
                lower.contains("succeeded") || lower.contains("heartbeat") ||
                lower.contains("online") -> "green"
            else -> "blue"
        }
        val summary = JSONObject().put("tag", "column_set").put("flex_mode", "none")
            .put("columns", JSONArray().put(JSONObject().put("tag", "column").put("width", "weighted").put("weight", 1)
                .put("background_style", "$color-50").put("padding", "12px")
                .put("elements", JSONArray().put(div(heading, "heading-3")))))
        return JSONObject().put("schema", "2.0")
            .put("config", JSONObject().put("width_mode", "default").put("enable_forward", false)
                .put("summary", JSONObject().put("content", if (en) "OpenSMS · Private Message" else "OpenSMS · 私密消息")))
            .put("header", JSONObject().put("title", plain("OpenSMS"))
                .put("subtitle", plain(if (en) "SMS Notifications & Device Bridge" else "短信通知与设备服务")).put("template", color))
            .put("body", JSONObject().put("padding", "12px").put("vertical_spacing", "12px")
                .put("elements", JSONArray().put(summary)
                    .put(div(lines.getOrElse(1) { if (en) "See result above." else "操作结果如上。" }))
                    .put(div(
                        if (en) "Displayed per active role & masking rules · Send commands via DM"
                        else "按当前授权与脱敏规则展示 · 命令请在私聊发送",
                        "notation",
                    ))))
    }
    fun bounded(text: String, maxBytes: Int = 16_000, language: BotLanguage = BotLanguage.ZH): JSONObject {
        require(maxBytes >= 4000)
        val suffix = truncationSuffix(language)
        var value = RelayRules.truncateUtf8(text, suffix = suffix)
        while (true) {
            val card = card(value, language)
            // Measure escaped embedding too: application messages put this JSON inside a string.
            if (JSONObject().put("content", card.toString()).toString().toByteArray(Charsets.UTF_8).size <= maxBytes) return card
            value = RelayRules.truncateUtf8(
                value,
                (value.toByteArray(Charsets.UTF_8).size * 0.7).toInt().coerceAtLeast(32),
                suffix,
            )
        }
    }
    internal fun truncationSuffix(language: BotLanguage): String =
        if (language == BotLanguage.EN) "\n[Truncated due to length]" else "\n[内容过长，已截断]"
    private fun plain(value: String) = JSONObject().put("tag", "plain_text").put("content", value)
    private fun div(value: String, size: String = "normal") = JSONObject().put("tag", "div").put("text", plain(value).put("text_size", size))
}
