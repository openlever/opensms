package io.github.openlever.opensms.network

import io.github.openlever.opensms.data.RelaySettings
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FeishuClientTest {
    private val config = RelaySettings(webhook = "https://open.feishu.cn/open-apis/bot/v2/hook/12345678-1234-1234-1234-123456789abc", secret = "demo")

    @Test fun signedPayloadUsesSecondsAndEscapesText() {
        val json = JSONObject(FeishuClient.createBody(config, "含引号\"和换行\n", 1599360473))
        assertEquals("interactive", json.getString("msg_type"))
        assertEquals("1599360473", json.getString("timestamp"))
        assertTrue(json.getJSONObject("card").toString().contains("含引号"))
        assertTrue(json.has("sign"))
        assertFalse(JSONObject(FeishuClient.createBody(config.copy(secret = ""), "test", 1)).has("sign"))
    }

    @Test fun payloadStaysBelowFeishuLimitEvenWithControlCharacters() {
        val body = FeishuClient.createBody(config, "\u0001\n\"🙂中文".repeat(10_000), 1)
        assertTrue(body.toByteArray(Charsets.UTF_8).size <= 19_000)
        JSONObject(body)
    }

    @Test fun businessErrorsDoNotBecomeSuccessBecauseHttpWas200() {
        assertTrue(FeishuClient.parseResponse("{\"code\":0}").success)
        assertTrue(FeishuClient.parseResponse("{\"StatusCode\":0}").success)
        assertFalse(FeishuClient.parseResponse("{\"code\":19021}").retryable)
        assertTrue(FeishuClient.parseResponse("{\"code\":11232}").retryable)
        assertFalse(FeishuClient.parseResponse("{}").success)
        assertFalse(FeishuClient.parseResponse("<html>error</html>").success)
    }

    @Test fun transportSendsJsonAndDoesNotFollowRedirects() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", server.url("/should-not-send")))
            val http = OkHttpClient.Builder().followRedirects(false).addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().url(server.url("/hook")).build())
            }.build()
            val result = FeishuClient(http).send(config, "hello")
            assertFalse(result.success)
            assertFalse(result.retryable)
            assertEquals(1, server.requestCount)
            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertTrue(JSONObject(request.body.readUtf8()).getJSONObject("card").toString().contains("hello"))
        }
    }
}
