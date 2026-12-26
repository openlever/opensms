package io.github.openlever.opensms.network

import io.github.openlever.opensms.core.RelayRules
import io.github.openlever.opensms.data.RelaySettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class SendResult(val success: Boolean, val retryable: Boolean = false, val description: String = "")

class FeishuClient(private val http: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
    .callTimeout(30, TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()) {
    private val lock = Mutex()
    private var lastRequestAt = 0L

    suspend fun send(config: RelaySettings, text: String): SendResult = lock.withLock {
        if (!RelayRules.validWebhook(config.webhook)) return@withLock SendResult(false, description = "机器人地址无效")
        delay((1_100 - (System.currentTimeMillis() - lastRequestAt)).coerceIn(0, 1_100))
        lastRequestAt = System.currentTimeMillis()
        withContext(Dispatchers.IO) {
            val body = createBody(config, text, System.currentTimeMillis() / 1000)
            val request = Request.Builder().url(config.webhook)
                .post(body.toRequestBody("application/json; charset=utf-8".toMediaType())).build()
            try {
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        SendResult(false, response.code == 429 || response.code in 500..599 || response.code == 408,
                            "HTTP ${response.code}：请检查网络与机器人配置")
                    } else {
                        // A bounded response prevents a misbehaving endpoint from exhausting memory.
                        val source = response.body?.source() ?: return@use SendResult(false, true, "服务器响应为空")
                        source.request(65_537)
                        if (source.buffer.size > 65_536) return@use SendResult(false, false, "服务器响应过大")
                        parseResponse(source.readUtf8())
                    }
                }
            } catch (_: IOException) { SendResult(false, true, "网络连接失败或超时，等待重试") }
        }
    }

    companion object {
        fun createBody(config: RelaySettings, text: String, timestamp: Long): String {
            val suffix = FeishuCards.truncationSuffix(config.botLanguage)
            var safeText = RelayRules.truncateUtf8(text, suffix = suffix)
            while (true) {
                val json = JSONObject().put("msg_type", "interactive")
                    .put("card", FeishuCards.bounded(safeText, language = config.botLanguage))
                if (config.secret.isNotBlank()) {
                    json.put("timestamp", timestamp.toString()).put("sign", RelayRules.signature(timestamp, config.secret))
                }
                val encoded = json.toString()
                if (encoded.toByteArray(Charsets.UTF_8).size <= 19_000) return encoded
                safeText = RelayRules.truncateUtf8(safeText, (safeText.toByteArray(Charsets.UTF_8).size * 0.75).toInt(), suffix)
            }
        }

        fun parseResponse(body: String): SendResult = runCatching {
            val json = JSONObject(body)
            val field = when { json.has("code") -> "code"; json.has("StatusCode") -> "StatusCode"; else -> "" }
            if (field.isEmpty()) return@runCatching SendResult(false, true, "无法识别飞书响应")
            val code = json.getInt(field)
            when (code) {
                0 -> SendResult(true)
                11232, 99991400, 99991401 -> SendResult(false, true, "机器人限流（$code），稍后重试")
                19021 -> SendResult(false, description = "签名校验失败：检查密钥和设备时间（19021）")
                19022 -> SendResult(false, description = "机器人 IP 白名单拒绝（19022）")
                19024 -> SendResult(false, description = "消息未包含机器人要求的关键词（19024）")
                else -> SendResult(false, description = "飞书拒绝请求（$code），请检查机器人配置")
            }
        }.getOrElse { SendResult(false, true, "飞书响应不是有效 JSON") }
    }
}
