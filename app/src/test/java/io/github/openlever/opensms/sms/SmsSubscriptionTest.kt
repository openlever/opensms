package io.github.openlever.opensms.sms

import io.github.openlever.opensms.data.RelaySettings
import org.junit.Assert.*
import org.junit.Test

class SmsSubscriptionTest {
    @Test fun platformAndLegacySubscriptionExtrasSupportBothIntegerWidths() {
        assertEquals(3, SmsSubscription.fromBroadcast(3, null))
        assertEquals(4, SmsSubscription.fromBroadcast(null, 4L))
        assertEquals(5, SmsSubscription.fromBroadcast(5L, 5))
        assertEquals(7, SmsSubscription.fromBroadcast(-1, 7))
    }

    @Test fun missingConflictingOrUnusableSubscriptionCannotIdentifyReceivingSim() {
        assertNull(SmsSubscription.fromBroadcast(null, null))
        assertNull(SmsSubscription.fromBroadcast(1, 2L))
        assertNull(SmsSubscription.fromBroadcast(Int.MAX_VALUE, Long.MAX_VALUE))
        assertNull(SmsSubscription.fromBroadcast(1L shl 32, "0"))
    }

    @Test fun liveSmsRequiresSelectedExactSubscriptionAndEnabledMonitoring() {
        val active = RelaySettings(monitoring = true, monitoredSubscriptionId = 3)
        assertTrue(SmsSubscription.accepts(active, 3))
        assertFalse(SmsSubscription.accepts(active, 1))
        assertFalse(SmsSubscription.accepts(active, -1))
        assertFalse(SmsSubscription.accepts(active.copy(monitoring = false), 3))
        assertFalse(SmsSubscription.accepts(active.copy(storageError = true), 3))
        assertFalse(SmsSubscription.accepts(active.copy(monitoredSubscriptionId = null), 3))
        assertFalse(SmsSubscription.accepts(active.copy(monitoredSubscriptionId = 1), 3))
    }
}
