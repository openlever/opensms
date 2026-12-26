package io.github.openlever.opensms.sms

import io.github.openlever.opensms.data.OutgoingSms

object OutgoingSmsResults {
    fun label(state: String) = when (state) {
        "awaiting" -> "旧版未发送任务"; "submitting" -> "正在提交"; "submitted" -> "已提交，等待系统回执"
        "sent" -> "系统报告已发送"; "failed" -> "发送失败"; "uncertain" -> "结果待核对"
        "cancelled" -> "已取消"; "expired" -> "已过期"; else -> "待核对"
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
