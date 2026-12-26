package io.github.openlever.opensms.access

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import okhttp3.*
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FeishuSocketTest {
    @Test fun realWebSocketReassemblesEventsSendsSdkHeartbeatAndAcknowledgesDurableWork() = runBlocking {
        exercise(false)
    }
    @Test fun failedStorageProducesRetryable500InsteadOfFalseAcknowledgement() = runBlocking {
        exercise(true)
    }
    private suspend fun exercise(failStorage: Boolean) = coroutineScope {
        MockWebServer().use { server ->
            val fromPhone = Channel<FeishuFrame>(8)
            val events = Channel<String>(8)
            val source = "{\"schema\":\"2.0\",\"event\":\"example\"}"
            server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    for ((index, body) in listOf(source.take(10), source.drop(10)).withIndex()) {
                        val frame = FeishuFrame(seqId = 10 + index.toLong(), logId = 20, service = 42, method = 1,
                            headers = listOf("type" to "event", "message_id" to "event1", "sum" to "2", "seq" to "$index"), payload = body.toByteArray())
                        webSocket.send(frame.encode().toByteString())
                    }
                }
                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    val frame = FeishuFrame.decode(bytes.toByteArray())
                    fromPhone.trySend(frame)
                    if (frame.header("type") == "ping") webSocket.send(frame.copy(headers = listOf("type" to "pong"),
                        payload = "{\"PingInterval\":1}".toByteArray()).encode().toByteString())
                }
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, null) }
            }))
            val endpoint = FeishuEndpoint(server.url("/ws").toString(), 42, 1)
            var opened = false
            val job = launch(Dispatchers.IO) {
                FeishuSocket(OkHttpClient()).run(endpoint, { opened = true }) { payload ->
                    events.send(payload.toString(Charsets.UTF_8)); if (failStorage) error("database failure")
                }
            }
            try {
                withTimeout(5_000) {
                    assertEquals(source, events.receive())
                    val frames = listOf(fromPhone.receive(), fromPhone.receive())
                    assertTrue(opened)
                    assertTrue(frames.any { it.method == 0 && it.header("type") == "ping" && it.service == 42 })
                    val ack = frames.single { it.method == 1 }
                    assertEquals(11L, ack.seqId); assertEquals("event1", ack.header("message_id"))
                    assertEquals(if (failStorage) 500 else 200, JSONObject(ack.payload!!.toString(Charsets.UTF_8)).getInt("code"))
                    assertFalse(ack.payload.toString(Charsets.UTF_8).contains("example"))
                }
            } finally { job.cancelAndJoin(); fromPhone.close(); events.close() }
        }
    }
}
