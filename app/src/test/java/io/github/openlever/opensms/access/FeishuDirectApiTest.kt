package io.github.openlever.opensms.access

import io.github.openlever.opensms.core.BotLanguage
import io.github.openlever.opensms.core.FeishuRegion
import io.github.openlever.opensms.data.RelaySettings
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FeishuDirectApiTest {
    private val config = RelaySettings(bridgeAppId = "cli_example00001", botAppSecret = "example-secret-00000000")
    @Test fun oauthJwtIsCachedAndPrivateRepliesUseOriginalActorAndStableUuid() {
        MockWebServer().use { server ->
            val jwt = "jwt-" + "x".repeat(5000)
            server.enqueue(MockResponse().setBody(JSONObject().put("code", 0).put("access_token", jwt).put("expires_in", 7200).toString()))
            server.enqueue(MockResponse().setBody("{\"code\":0}"))
            server.enqueue(MockResponse().setBody("{\"code\":0}"))
            val api = FeishuDirectApi(OkHttpClient(), server.url("").toString().trimEnd('/'), server.url("/token").toString())
            repeat(2) { api.send(config, "ou_actor0001", "秘密短信", "stable-id") { true } }
            val auth = server.takeRequest(); val body = JSONObject(auth.body.readUtf8())
            assertEquals("client_credentials", body.getString("grant_type"))
            assertEquals(config.botAppSecret, body.getString("client_secret"))
            val request = server.takeRequest(); val reply = JSONObject(request.body.readUtf8())
            assertEquals("/open-apis/im/v1/messages?receive_id_type=open_id", request.path)
            assertEquals("Bearer $jwt", request.getHeader("Authorization"))
            assertEquals("ou_actor0001", reply.getString("receive_id"))
            assertEquals("stable-id", reply.getString("uuid"))
            assertEquals("interactive", reply.getString("msg_type"))
            val card = JSONObject(reply.getString("content"))
            assertEquals("2.0", card.getString("schema"))
            assertTrue(card.toString().contains("秘密短信"))
            assertEquals(3, server.requestCount)
        }
    }
    @Test fun guardAfterTokenFetchPreventsRevokedContentFromBeingSent() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("{\"code\":0,\"access_token\":\"jwt\",\"expires_in\":7200}"))
            val api = FeishuDirectApi(OkHttpClient(), server.url("").toString(), server.url("/token").toString())
            assertThrows(IllegalStateException::class.java) { api.send(config, "ou_actor0001", "SMS", "id") { false } }
            assertEquals(1, server.requestCount)
        }
    }
    @Test fun expiredTokenRefreshesAndCredentialFailureDoesNotExposeSecret() {
        MockWebServer().use { server ->
            var now = 1000L
            repeat(2) { server.enqueue(MockResponse().setBody("{\"code\":0,\"access_token\":\"jwt\",\"expires_in\":120}")) }
            server.enqueue(MockResponse().setResponseCode(400).setBody("{\"code\":20002,\"error_description\":\"${config.botAppSecret}\"}"))
            val api = FeishuDirectApi(OkHttpClient(), server.url("").toString(), server.url("/token").toString()) { now }
            api.prepare(config); now += 61_000; api.prepare(config); now += 61_000
            val error = assertThrows(java.io.IOException::class.java) { api.prepare(config) }
            assertFalse(error.message!!.contains(config.botAppSecret))
            assertEquals(3, server.requestCount)
        }
    }
    @Test fun bootstrapUsesOfficialFieldNamesAndRejectsInsecureWebSocketUrl() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("{\"code\":0,\"data\":{\"URL\":\"wss://msg-frontier.feishu.cn/ws?service_id=42\",\"ClientConfig\":{\"PingInterval\":90}}}"))
            server.enqueue(MockResponse().setBody("{\"code\":0,\"data\":{\"URL\":\"ws://host/ws?service_id=42\"}}"))
            val api = FeishuDirectApi(OkHttpClient(), server.url("").toString().trimEnd('/'))
            assertEquals(90L, api.endpoint(config).pingSeconds)
            val request = server.takeRequest()
            assertEquals("/callback/ws/endpoint", request.path)
            assertEquals(config.botAppSecret, JSONObject(request.body.readUtf8()).getString("AppSecret"))
            assertThrows(IllegalArgumentException::class.java) { api.endpoint(config) }
        }
    }
    @Test fun larkGlobalRoutesToLarkHostsValidatesRegionWsHostAndIsolatesTokenCache() {
        MockWebServer().use { server ->
            val seenHosts = mutableListOf<String>()
            val http = OkHttpClient.Builder().followRedirects(false).addInterceptor { chain ->
                val original = chain.request().url
                seenHosts += "${original.host}${original.encodedPath}"
                val rewritten = server.url(original.encodedPath + (original.encodedQuery?.let { "?$it" } ?: ""))
                chain.proceed(chain.request().newBuilder().url(rewritten).build())
            }.build()
            server.enqueue(MockResponse().setBody("{\"code\":0,\"access_token\":\"jwt-cn\",\"expires_in\":7200}"))
            server.enqueue(MockResponse().setBody("{\"code\":0,\"access_token\":\"jwt-lark\",\"expires_in\":7200}"))
            server.enqueue(MockResponse().setBody("{\"code\":0}"))
            server.enqueue(MockResponse().setBody("{\"code\":0,\"data\":{\"URL\":\"wss://msg-frontier.larksuite.com/ws?service_id=7\",\"ClientConfig\":{\"PingInterval\":60}}}"))
            server.enqueue(MockResponse().setBody("{\"code\":0,\"data\":{\"URL\":\"wss://msg-frontier.feishu.cn/ws?service_id=7\"}}"))

            val api = FeishuDirectApi(http)
            assertEquals("jwt-cn", api.prepare(config))
            val lark = config.copy(bridgeRegion = FeishuRegion.LARK_GLOBAL, botLanguage = BotLanguage.EN)
            api.send(lark, "ou_actor0001", "Test reply", "uuid-lark") { true }
            assertEquals(7, api.endpoint(lark).serviceId)
            assertThrows(IllegalArgumentException::class.java) { api.endpoint(lark) }

            assertEquals(
                listOf(
                    "accounts.feishu.cn/oauth/v3/token",
                    "accounts.larksuite.com/oauth/v3/token",
                    "open.larksuite.com/open-apis/im/v1/messages",
                    "open.larksuite.com/callback/ws/endpoint",
                    "open.larksuite.com/callback/ws/endpoint",
                ),
                seenHosts,
            )
            server.takeRequest()
            server.takeRequest()
            val sendReq = server.takeRequest()
            assertEquals("Bearer jwt-lark", sendReq.getHeader("Authorization"))
            val card = JSONObject(JSONObject(sendReq.body.readUtf8()).getString("content"))
            assertTrue(card.toString().contains("Private Message"))
        }
    }
}
