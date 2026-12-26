package io.github.openlever.opensms.sms

import io.github.openlever.opensms.data.OutgoingSms
import org.junit.Assert.*
import org.junit.Test

class OutgoingSmsResultsTest {
    private val row = OutgoingSms("token", "command", "actor", "app", "tenant", 0, "13800000000", "secret", 100, 200, 1, 2, "submitting")
    @Test fun multipartCallbacksCanArriveBeforeSubmitReturnsAndDuplicatesAreIgnored() {
        val first = OutgoingSmsResults.apply(row, 1, true, -1)!!
        assertEquals("submitted", first.state); assertEquals("", first.body)
        assertNull(OutgoingSmsResults.apply(first, 1, true, -1))
        val complete = OutgoingSmsResults.apply(first, 0, true, -1)!!
        assertEquals("sent", complete.state); assertTrue(complete.result.contains("不代表"))
        assertNull(OutgoingSmsResults.apply(complete, 0, false, 1))
    }
    @Test fun partialFailureIsTerminalAndCannotBeOverwrittenByLaterSuccess() {
        val failed = OutgoingSmsResults.apply(row, 0, false, 2)!!
        assertEquals("failed", failed.state); assertTrue(failed.result.contains("其他分段可能已发送"))
        assertNull(OutgoingSmsResults.apply(failed, 1, true, -1))
        assertNull(OutgoingSmsResults.apply(row, 2, true, -1))
        assertNull(OutgoingSmsResults.apply(row.copy(state = "awaiting"), 0, true, -1))
    }
}
