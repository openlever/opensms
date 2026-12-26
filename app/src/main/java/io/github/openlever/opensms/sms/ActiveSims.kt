package io.github.openlever.opensms.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat

internal data class ActiveSim(val subscriptionId: Int, val label: String)

// Null means the list could not be read. An empty list means Android reported no active SIMs.
internal fun readActiveSims(context: Context): List<ActiveSim>? {
    val manager = context.getSystemService(SubscriptionManager::class.java) ?: return null
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED)
        return null
    return try {
        manager.activeSubscriptionInfoList.orEmpty()
            .sortedWith(compareBy<android.telephony.SubscriptionInfo> { if (it.simSlotIndex >= 0) it.simSlotIndex else Int.MAX_VALUE }.thenBy { it.subscriptionId })
            .mapNotNull { info ->
            val id = SmsSubscription.specificId(info.subscriptionId) ?: return@mapNotNull null
            val slot = info.simSlotIndex.takeIf { it >= 0 }?.let { "SIM ${it + 1}" }
            val name = info.displayName?.toString()?.trim()?.takeIf { it.isNotEmpty() && it != slot }
            val type = if (info.isEmbedded) "eSIM" else null
            ActiveSim(id, listOfNotNull(slot, name, type).joinToString(" · ").ifBlank { "SIM" })
        }
    } catch (_: SecurityException) {
        null
    } catch (_: UnsupportedOperationException) {
        null
    } catch (_: IllegalStateException) {
        null
    }
}
