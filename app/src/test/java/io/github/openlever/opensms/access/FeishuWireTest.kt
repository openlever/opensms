package io.github.openlever.opensms.access

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.Base64

class FeishuWireTest {
    private fun vector(name: String): ByteArray {
        val json = JSONObject(javaClass.getResource("/feishu-wire-vectors.json")!!.readText())
        return Base64.getDecoder().decode(json.getString(name))
    }
    @Test fun officialSdkPingAndEventVectorsRoundTripIncludingUnsigned64() {
        assertArrayEquals(vector("ping"), FeishuFrame.ping(42).encode())
        val event = FeishuFrame.decode(vector("event"))
        assertEquals(-2L, event.seqId); assertEquals(123L, event.logId)
        assertEquals("trace-123", event.logIdNew); assertEquals("event", event.header("type"))
        assertEquals("{\"schema\":\"2.0\"}", event.payload!!.toString(Charsets.UTF_8))
        assertArrayEquals(vector("event"), event.encode())
    }
    @Test fun malformedFramesAreRejectedAndUnknownFieldsAreSkipped() {
        for (bytes in listOf(byteArrayOf(), byteArrayOf(8, -128), vector("event").dropLast(1).toByteArray(), byteArrayOf(0))) {
            assertThrows(IllegalArgumentException::class.java) { FeishuFrame.decode(bytes) }
        }
        val unknown = vector("ping") + byteArrayOf(0x50, 0x01)
        assertArrayEquals(vector("ping"), FeishuFrame.decode(unknown).encode())
    }
    @Test fun outOfOrderFragmentsReassembleAndExpireWithBounds() {
        var now = 1_000L
        val fragments = FeishuFragments { now }
        fun frame(seq: Int, body: String, count: Int = 2) = FeishuFrame(method = 1,
            headers = listOf("message_id" to "msg", "sum" to "$count", "seq" to "$seq"), payload = body.toByteArray())
        assertNull(fragments.combine(frame(1, "B")))
        assertArrayEquals("AB".toByteArray(), fragments.combine(frame(0, "A")))
        assertNull(fragments.combine(frame(0, "old")))
        now += 5_001
        assertNull(fragments.combine(frame(1, "B")))
        assertArrayEquals("newB".toByteArray(), fragments.combine(frame(0, "new")))
        assertThrows(IllegalArgumentException::class.java) { fragments.combine(frame(-1, "A")) }
        assertThrows(IllegalArgumentException::class.java) { fragments.combine(frame(0, "A", 300)) }
    }
    @Test fun acknowledgementRetainsRoutingAndDoesNotEchoEventContent() {
        val event = FeishuFrame.decode(vector("event"))
        val ack = FeishuFrame.decode(event.copy(payload = "{\"code\":200}".toByteArray(), headers = event.headers + ("biz_rt" to "1")).encode())
        assertEquals(event.seqId, ack.seqId); assertEquals(event.service, ack.service)
        assertEquals("1", ack.header("biz_rt")); assertEquals(200, JSONObject(ack.payload!!.toString(Charsets.UTF_8)).getInt("code"))
    }
}
