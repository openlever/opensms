package io.github.openlever.opensms.sms

import io.github.openlever.opensms.core.BotLanguage
import io.github.openlever.opensms.data.OutgoingSms

object OutgoingSmsResults {
    private val PART_FAILED_REGEX = Regex("^至少一段发送失败（系统码(-?\\d+)）；其他分段可能已发送，请核对后再决定是否新建任务$")
    private val PART_PROGRESS_REGEX = Regex("^系统已报告(\\d+)/(\\d+)段发送成功$")

    fun label(state: String, language: BotLanguage = BotLanguage.ZH): String = if (language == BotLanguage.EN) {
        when (state) {
            "awaiting" -> "Legacy unsent task"
            "submitting" -> "Submitting"
            "submitted" -> "Submitted, awaiting carrier receipt"
            "sent" -> "Reported sent by Android"
            "failed" -> "Send failed"
            "uncertain" -> "Uncertain — review on phone"
            "cancelled" -> "Cancelled"
            "expired" -> "Expired"
            else -> "Needs review"
        }
    } else {
        when (state) {
            "awaiting" -> "旧版未发送任务"; "submitting" -> "正在提交"; "submitted" -> "已提交，等待系统回执"
            "sent" -> "系统报告已发送"; "failed" -> "发送失败"; "uncertain" -> "结果待核对"
            "cancelled" -> "已取消"; "expired" -> "已过期"; else -> "待核对"
        }
    }

    fun describe(raw: String, language: BotLanguage = BotLanguage.ZH): String {
        if (language != BotLanguage.EN || raw.isBlank()) return raw
        PART_FAILED_REGEX.matchEntire(raw)?.let {
            return "At least one segment failed (code ${it.groupValues[1]}); other segments may have sent. Verify before retrying."
        }
        PART_PROGRESS_REGEX.matchEntire(raw)?.let {
            return "Android reported ${it.groupValues[1]}/${it.groupValues[2]} segments sent"
        }
        return when (raw) {
            "已提交手机，等待系统分段发送回执；不会自动重发" -> "Submitted to phone, awaiting multipart receipts; will not auto-resend."
            "提交结果不确定，请核对手机与运营商记录；不会自动重发" -> "Submission outcome uncertain. Check phone and carrier logs; will not auto-resend."
            "系统报告全部分段已发送；不代表对方收到或已读" -> "Android reported all segments sent (does not guarantee delivery or read)."
            else -> raw
        }
    }

    fun apply(row: OutgoingSms, part: Int, success: Boolean, resultCode: Int): OutgoingSms? {
        if (row.state !in setOf("submitting", "submitted", "uncertain") || part !in 0 until row.partCount) return null
        val completed = row.sentParts.split(',').mapNotNull { it.toIntOrNull() }.toMutableSet()
        if (!completed.add(part)) return null
        val finished = !success || completed.size == row.partCount
        val state = if (!success) "failed" else if (finished) "sent" else "submitted"
        val result = if (!success) "至少一段发送失败（系统码$resultCode）；其他分段可能已发送，请核对后再决定是否新建任务"
            else if (finished) "系统报告全部分段已发送；不代表对方收到或已读"
            else "系统已报告${completed.size}/${row.partCount}段发送成功"
        return row.copy(body = "", state = state, sentParts = completed.sorted().joinToString(","), result = result)
    }
}
