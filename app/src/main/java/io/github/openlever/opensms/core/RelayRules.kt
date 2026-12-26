package io.github.openlever.opensms.core

import java.net.URI
import java.nio.charset.StandardCharsets.UTF_8
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object RelayRules {
    fun validWebhook(value: String): Boolean = runCatching {
        val uri = URI(value)
        uri.scheme == "https" && uri.host in setOf("open.feishu.cn", "open.larksuite.com") &&
            uri.port == -1 && uri.rawQuery == null && uri.rawFragment == null && uri.rawUserInfo == null &&
            Regex("/open-apis/bot/v2/hook/[A-Za-z0-9-]{16,128}").matches(uri.rawPath ?: "")
    }.getOrDefault(false)

    fun signature(timestamp: Long, secret: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec("$timestamp\n$secret".toByteArray(UTF_8), "HmacSHA256"))
        return Base64.getEncoder().encodeToString(mac.doFinal(byteArrayOf()))
    }

    fun hash(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(UTF_8)).joinToString("") { "%02x".format(it) }

    fun fingerprint(sender: String, body: String, timestamp: Long, sim: Int): String =
        hash("${sender.length}:$sender|$timestamp|$sim|$body")

    fun matches(sender: String, body: String, senderRule: String, bodyRule: String): Boolean =
        (senderRule.isBlank() || sender.contains(senderRule.trim(), true)) &&
            (bodyRule.isBlank() || body.contains(bodyRule.trim(), true))

    // Deliberately conservative: all isolated 4–8 digit sequences, not an OTP classifier.
    fun redact(body: String): String = body.replace(Regex("(?<![0-9])[0-9]{4,8}(?![0-9])"), "••••")

    fun truncateUtf8(text: String, maxBytes: Int = 12_000): String {
        require(maxBytes >= 32)
        if (text.toByteArray(UTF_8).size <= maxBytes) return text
        val suffix = "\n[内容过长，已截断]"
        val budget = maxBytes - suffix.toByteArray(UTF_8).size
        var end = 0
        var bytes = 0
        while (end < text.length) {
            val point = text.codePointAt(end)
            val size = when { point <= 0x7f -> 1; point <= 0x7ff -> 2; point <= 0xffff -> 3; else -> 4 }
            if (bytes + size > budget) break
            bytes += size
            end += Character.charCount(point)
        }
        return text.substring(0, end) + suffix
    }

    fun backoffMillis(attempt: Int): Long = (30_000L * (1L shl (attempt - 1).coerceIn(0, 10)))
        .coerceAtMost(6 * 60 * 60 * 1000L)
}
