package io.github.openlever.opensms.network

import io.github.openlever.opensms.core.BotLanguage
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FeishuCardsTest {
    @Test fun smsMarkupRemainsPlainTextAndPreviewDoesNotLeakContent() {
        val text = "新短信通知\n<at id=all></at> **secret** [link](https://example.com)"
        val card = FeishuCards.card(text)
        assertEquals("2.0", card.getString("schema"))
        assertFalse(card.getJSONObject("config").getBoolean("enable_forward"))
        assertFalse(card.getJSONObject("config").getJSONObject("summary").toString().contains("secret"))
        val elements = card.getJSONObject("body").getJSONArray("elements")
        assertEquals(3, elements.length())
        assertEquals("column_set", elements.getJSONObject(0).getString("tag"))
        val content = elements.getJSONObject(1).getJSONObject("text")
        assertEquals("plain_text", content.getString("tag"))
        assertEquals(text.substringAfter('\n'), content.getString("content"))
        assertFalse(card.toString().contains("\"behaviors\""))
    }
    @Test fun escapedApplicationAndWebhookPayloadsStayWithinLimits() {
        val input = "通知\n" + "\u0001\n\"🙂中文".repeat(10_000)
        val card = FeishuCards.bounded(input)
        assertTrue(JSONObject().put("content", card.toString()).toString().toByteArray().size <= 16_000)
        assertTrue(card.toString().contains("内容过长"))
        val payload = JSONObject(FeishuClient.createBody(io.github.openlever.opensms.data.RelaySettings(), input, 1))
        assertEquals("interactive", payload.getString("msg_type"))
        assertTrue(payload.toString().toByteArray().size <= 19_000)
    }
    @Test fun semanticHeadersUseConsistentColors() {
        assertEquals("green", FeishuCards.card("每日心跳\n在线").getJSONObject("header").getString("template"))
        assertEquals("red", FeishuCards.card("权限不足\n拒绝").getJSONObject("header").getString("template"))
        assertEquals("orange", FeishuCards.card("确认发送手机短信\n预览").getJSONObject("header").getString("template"))
    }
    @Test fun englishCardsRenderEnglishChromeTruncationAndSemanticColors() {
        val card = FeishuCards.card("Daily Heartbeat · Device Online\nAll good", BotLanguage.EN)
        assertEquals("green", card.getJSONObject("header").getString("template"))
        assertEquals("OpenSMS", card.getJSONObject("header").getJSONObject("title").getString("content"))
        assertEquals("OpenSMS · Private Message", card.getJSONObject("config").getJSONObject("summary").getString("content"))
        assertEquals("red", FeishuCards.card("Permission denied\nAdmin only", BotLanguage.EN).getJSONObject("header").getString("template"))
        val longCard = FeishuCards.bounded("Alert\n" + "hello ".repeat(5000), language = BotLanguage.EN)
        assertTrue(longCard.toString().contains("Truncated due to length"))
    }
}
