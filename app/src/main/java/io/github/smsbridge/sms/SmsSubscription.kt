package io.github.smsbridge.sms

import io.github.smsbridge.data.RelaySettings

internal object SmsSubscription {
    // Int.MAX_VALUE is Android's sentinel for the default SIM, not a specific subscription.
    fun specificId(value: Any?): Int? = when (value) {
        is Int -> value.takeIf { it in 0 until Int.MAX_VALUE }
        is Long -> value.takeIf { it in 0 until Int.MAX_VALUE.toLong() }?.toInt()
        else -> null
    }

    fun fromBroadcast(platformExtra: Any?, legacyExtra: Any?): Int? {
        val platform = specificId(platformExtra)
        val legacy = specificId(legacyExtra)
        if (platform != null && legacy != null && platform != legacy) return null
        return platform ?: legacy
    }

    fun accepts(config: RelaySettings, receivedOn: Int): Boolean =
        !config.storageError && config.monitoring && specificId(receivedOn) != null &&
            config.monitoredSubscriptionId == receivedOn
}
