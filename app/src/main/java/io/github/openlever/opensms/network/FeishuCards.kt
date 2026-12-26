package io.github.openlever.opensms.network

import io.github.openlever.opensms.core.RelayRules
import org.json.JSONArray
import org.json.JSONObject

/** All external text stays plain_text, including SMS that contains card markup or @ syntax. */
object FeishuCards {
    fun card(text: String): JSONObject {
        val lines = text.split('\n', limit = 2)
        val heading = lines.first().ifBlank { "短信桥消息" }.take(120)
        val color = when {
            heading.contains("失败") || heading.contains("权限不足") -> "red"
            heading.contains("确认") -> "orange"
            heading.contains("成功") || heading.contains("心跳") -> "green"
            else -> "blue"
        }
        val summary = JSONObject().put("tag", "column_set").put("flex_mode", "none")
            .put("columns", JSONArray().put(JSONObject().put("tag", "column").put("width", "weighted").put("weight", 1)
                .put("background_style", "$color-50").put("padding", "12px")
                .put("elements", JSONArray().put(div(heading, "heading-3")))))
        return JSONObject().put("schema", "2.0")
            .put("config", JSONObject().put("width_mode", "default").put("enable_forward", false)
                .put("summary", JSONObject().put("content", "短信桥 · 私密消息")))
            .put("header", JSONObject().put("title", plain("短信桥"))
                .put("subtitle", plain("短信通知与设备服务")).put("template", color))
            .put("body", JSONObject().put("padding", "12px").put("vertical_spacing", "12px")
                .put("elements", JSONArray().put(summary)
                    .put(div(lines.getOrElse(1) { "操作结果如上。" }))
                    .put(div("按当前授权与脱敏规则展示 · 命令请在私聊发送", "notation"))))
    }
    fun bounded(text: String, maxBytes: Int = 16_000): JSONObject {
        require(maxBytes >= 4000)
        var value = RelayRules.truncateUtf8(text)
        while (true) {
            val card = card(value)
            // Measure escaped embedding too: application messages put this JSON inside a string.
            if (JSONObject().put("content", card.toString()).toString().toByteArray(Charsets.UTF_8).size <= maxBytes) return card
            value = RelayRules.truncateUtf8(value, (value.toByteArray(Charsets.UTF_8).size * 0.7).toInt().coerceAtLeast(32))
        }
    }
    private fun plain(value: String) = JSONObject().put("tag", "plain_text").put("content", value)
    private fun div(value: String, size: String = "normal") = JSONObject().put("tag", "div").put("text", plain(value).put("text_size", size))
}
