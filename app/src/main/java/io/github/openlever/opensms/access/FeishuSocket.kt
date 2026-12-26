package io.github.openlever.opensms.access

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import okhttp3.*
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

internal class FeishuSocket(private val http: OkHttpClient) {
    suspend fun run(endpoint: FeishuEndpoint, onOpen: () -> Unit, onEvent: suspend (ByteArray) -> Unit): Nothing = coroutineScope {
        val incoming = Channel<ByteArray>(32)
        val opened = CompletableDeferred<Unit>()
        val ended = CompletableDeferred<Unit>()
        val socket = http.newBuilder().readTimeout(0, TimeUnit.SECONDS).callTimeout(0, TimeUnit.SECONDS)
            .pingInterval(30, TimeUnit.SECONDS).build().newWebSocket(Request.Builder().url(endpoint.url).build(), object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) { opened.complete(Unit) }
                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    if (bytes.size > FeishuFrame.MAX_BYTES || incoming.trySend(bytes.toByteArray()).isFailure) {
                        webSocket.close(1009, "Event buffer exceeded"); ended.completeExceptionally(IOException("事件缓存超过限制"))
                    }
                }
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, null) }
                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { ended.complete(Unit) }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    val error = IOException("飞书长连接中断，请检查网络或应用长连接配置")
                    opened.completeExceptionally(error); ended.completeExceptionally(error)
                }
            })
        try {
            withTimeout(20_000) { opened.await() }
            onOpen()
            val pingSeconds = AtomicLong(endpoint.pingSeconds)
            val lastPong = AtomicLong(System.nanoTime())
            val fragments = FeishuFragments()
            launch {
                for (raw in incoming) {
                    val frame = FeishuFrame.decode(raw)
                    if (frame.method == 0 && frame.header("type") == "pong") {
                        lastPong.set(System.nanoTime())
                        frame.payload?.takeIf { it.isNotEmpty() }?.let {
                            pingSeconds.set(JSONObject(it.toString(Charsets.UTF_8)).optLong("PingInterval", pingSeconds.get()).coerceIn(1, 3600))
                        }
                    } else if (frame.method == 1 && frame.header("type") == "event") {
                        val payload = fragments.combine(frame) ?: continue
                        val started = System.nanoTime()
                        val code = try { onEvent(payload); 200 }
                        catch (cancelled: CancellationException) { throw cancelled }
                        catch (_: Exception) { 500 } // Never acknowledge an event that failed durable storage.
                        val ack = frame.copy(headers = frame.headers + ("biz_rt" to ((System.nanoTime() - started) / 1_000_000).toString()),
                            payload = "{\"code\":$code}".toByteArray())
                        check(socket.send(ack.encode().toByteString())) { "事件确认失败" }
                    }
                }
            }
            launch {
                while (isActive) {
                    check(System.nanoTime() - lastPong.get() <= pingSeconds.get() * 3_000_000_000L) { "飞书心跳超时" }
                    check(socket.send(FeishuFrame.ping(endpoint.serviceId).encode().toByteString())) { "心跳发送失败" }
                    delay(pingSeconds.get() * 1000)
                }
            }
            ended.await()
            throw IOException("飞书已断开长连接")
        } finally { incoming.close(); socket.cancel() }
    }
}
