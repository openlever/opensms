package io.github.smsbridge.access

import com.google.re2j.Pattern
import io.github.smsbridge.data.SmsRecord
import java.net.URI

enum class FeishuRole(val label: String) { ADMIN("管理员"), NORMAL("普通用户"), RESTRICTED("限定用户") }

data class FeishuUserGrant(
    val openId: String,
    val name: String = "",
    val role: FeishuRole = FeishuRole.NORMAL,
    val titlePattern: String = "",
    val bodyPattern: String = "",
    val enabled: Boolean = true,
)

object AccessPolicy {
    const val WINDOW_MILLIS = 15 * 60_000L
    const val RECENT_LIMIT = 5
    fun title(record: SmsRecord): String = record.body.lineSequence().firstOrNull { it.isNotBlank() }?.take(120).orEmpty()
    fun validOpenId(value: String) = Regex("ou_[A-Za-z0-9_-]{8,128}").matches(value)

    fun validate(grant: FeishuUserGrant) {
        require(validOpenId(grant.openId)) { "请输入当前飞书应用下的有效 open_id（ou_ 开头）" }
        require(grant.name.length <= 80) { "备注名称最多 80 字" }
        if (grant.role == FeishuRole.RESTRICTED) {
            require(grant.titlePattern.isNotBlank() || grant.bodyPattern.isNotBlank()) { "限定用户至少需要一条标题或正文正则" }
        }
        for (rule in listOf(grant.titlePattern, grant.bodyPattern)) {
            require(rule.length <= 500) { "每条正则最多 500 字" }
            if (rule.isNotBlank()) try { Pattern.compile(rule) }
            catch (_: Exception) { throw IllegalArgumentException("正则无效；使用 RE2 语法，不支持环视和回溯引用") }
        }
    }

    fun visible(grant: FeishuUserGrant?, records: List<SmsRecord>, now: Long): List<SmsRecord> {
        if (grant == null || !grant.enabled) return emptyList()
        if (grant.role == FeishuRole.ADMIN) return records.sortedWith(compareByDescending<SmsRecord> { it.receivedAt }.thenBy { it.id })
        val compiledTitle = runCatching { compile(grant.titlePattern) }.getOrElse { return emptyList() }
        val compiledBody = runCatching { compile(grant.bodyPattern) }.getOrElse { return emptyList() }
        if (grant.role == FeishuRole.RESTRICTED && compiledTitle == null && compiledBody == null) return emptyList()
        // Filter before LIMIT for assigned patterns; personal search is applied only after this set is fixed.
        return records.asSequence().filter { it.receivedAt in (now - WINDOW_MILLIS)..now }
            .filter { grant.role != FeishuRole.RESTRICTED ||
                (compiledTitle?.matcher(title(it))?.find() == true || compiledBody?.matcher(it.body)?.find() == true) }
            .sortedWith(compareByDescending<SmsRecord> { it.receivedAt }.thenBy { it.id })
            .take(RECENT_LIMIT).toList()
    }

    fun validBridgeUrl(value: String): Boolean = runCatching {
        val uri = URI(value)
        uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.rawUserInfo == null &&
            uri.rawQuery == null && uri.rawFragment == null && uri.rawPath in setOf("", "/")
    }.getOrDefault(false)

    private fun compile(rule: String): Pattern? = if (rule.isBlank()) null else Pattern.compile(rule)
}
