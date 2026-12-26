package io.github.openlever.opensms.core

import io.github.openlever.opensms.data.RelaySettings
import java.util.Locale

enum class ConnectionMode(val label: String) {
    APP_LONG_CONNECTION("应用机器人长连接"), GROUP_WEBHOOK("群机器人 Webhook")
}

enum class FeishuRegion(
    val apiBase: String,
    val tokenUrl: String,
    val hostSuffix: String,
) {
    FEISHU_CN(
        apiBase = "https://open.feishu.cn",
        tokenUrl = "https://accounts.feishu.cn/oauth/v3/token",
        hostSuffix = ".feishu.cn",
    ),
    LARK_GLOBAL(
        apiBase = "https://open.larksuite.com",
        tokenUrl = "https://accounts.larksuite.com/oauth/v3/token",
        hostSuffix = ".larksuite.com",
    );

    fun matchesWebSocketHost(host: String): Boolean {
        val normalized = host.lowercase(Locale.ROOT)
        return normalized.endsWith(hostSuffix) && normalized.length > hostSuffix.length
    }

    companion object {
        fun fromStored(value: String?): FeishuRegion = entries.firstOrNull { it.name == value } ?: FEISHU_CN
    }
}

enum class BotLanguage {
    ZH,
    EN;

    companion object {
        fun fromStored(value: String?): BotLanguage = entries.firstOrNull { it.name == value } ?: ZH
    }
}

object ConnectionPolicy {
    fun switch(config: RelaySettings, mode: ConnectionMode): RelaySettings {
        require(!config.storageError) { "请先恢复有效配置，再切换连接方式" }
        if (config.connectionMode == mode) return config
        return config.copy(accessControlEnabled = mode == ConnectionMode.APP_LONG_CONNECTION,
            bridgeEnabled = false, autoForward = false, remoteSmsEnabled = false, noticeEpoch = config.noticeEpoch + 1)
    }
    fun canForward(config: RelaySettings) = config.connectionMode == ConnectionMode.GROUP_WEBHOOK &&
        !config.storageError && config.monitoring && config.autoForward && RelayRules.validWebhook(config.webhook)
    fun configured(config: RelaySettings): Boolean = !config.storageError && when (config.connectionMode) {
        ConnectionMode.GROUP_WEBHOOK -> RelayRules.validWebhook(config.webhook)
        ConnectionMode.APP_LONG_CONNECTION -> Regex("cli_[A-Za-z0-9]{8,80}").matches(config.bridgeAppId) &&
            config.botAppSecret.length in 16..512 && config.botAppSecret.none { it.isWhitespace() || it.isISOControl() }
    }
}
