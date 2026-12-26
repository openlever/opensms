package io.github.openlever.opensms.core

import io.github.openlever.opensms.data.RelaySettings

enum class ConnectionMode(val label: String) {
    APP_LONG_CONNECTION("应用机器人长连接"), GROUP_WEBHOOK("群机器人 Webhook")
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
