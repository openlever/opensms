package io.github.openlever.opensms.access

import io.github.openlever.opensms.BuildConfig
import io.github.openlever.opensms.core.FeishuRegion
import io.github.openlever.opensms.data.RelaySettings
import io.github.openlever.opensms.network.FeishuCards
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

internal data class FeishuEndpoint(val url: String, val serviceId: Int, val pingSeconds: Long)

internal class FeishuDirectApi(
    internal val http: OkHttpClient = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS).callTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build(),
    private val base: String? = null,
    private val tokenUrl: String? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private var cachedFor: Triple<FeishuRegion, String, String>? = null
    private var cachedToken = ""
    private var validUntil = 0L

    private fun apiBase(config: RelaySettings): String = (base ?: config.bridgeRegion.apiBase).trimEnd('/')
    private fun authTokenUrl(config: RelaySettings): String = tokenUrl ?: config.bridgeRegion.tokenUrl

    fun endpoint(config: RelaySettings): FeishuEndpoint {
        val value = post("${apiBase(config)}/callback/ws/endpoint", JSONObject().put("AppID", config.bridgeAppId).put("AppSecret", config.botAppSecret))
        val data = value.getJSONObject("data")
        val url = data.getString("URL")
        // Only the trusted bootstrap response supplies the URL; validate scheme, region host suffix, and URL parts.
        val parsed = url.replaceFirst("wss://", "https://").toHttpUrl()
        require(
            url.startsWith("wss://") &&
                parsed.username.isEmpty() &&
                parsed.password.isEmpty() &&
                parsed.fragment == null &&
                config.bridgeRegion.matchesWebSocketHost(parsed.host),
        ) { "飞书长连接地址无效" }
        val service = parsed.queryParameter("service_id")?.toIntOrNull() ?: error("飞书未返回服务ID")
        return FeishuEndpoint(url, service, (data.optJSONObject("ClientConfig")?.optLong("PingInterval", 120) ?: 120).coerceIn(1, 3600))
    }
    @Synchronized
    fun prepare(config: RelaySettings): String {
        val identity = Triple(config.bridgeRegion, config.bridgeAppId, config.botAppSecret)
        if (cachedFor == identity && clock() < validUntil) return cachedToken
        val value = post(authTokenUrl(config), JSONObject().put("grant_type", "client_credentials")
            .put("client_id", config.bridgeAppId).put("client_secret", config.botAppSecret))
        val token = value.getString("access_token")
        require(token.isNotBlank() && token.length <= 32_768) { "飞书访问凭证无效" }
        val seconds = value.getLong("expires_in"); require(seconds > 0)
        cachedFor = identity; cachedToken = token
        validUntil = clock() + (seconds.coerceAtMost(7200) - 60).coerceAtLeast(0) * 1000
        return token
    }
    @Synchronized
    fun invalidateToken() { validUntil = 0 }

    internal fun contactGet(config: RelaySettings, path: List<String>, params: List<Pair<String, String>>): JSONObject {
        val url = apiBase(config).toHttpUrl().newBuilder().addPathSegments("open-apis/contact/v3")
        path.forEach { url.addPathSegment(it) }
        params.forEach { (name, value) -> url.addQueryParameter(name, value) }
        val request = Request.Builder().url(url.build()).header("Authorization", "Bearer ${prepare(config)}")
            .header("User-Agent", "OpenSMS-Android/${BuildConfig.VERSION_NAME}").build()
        return try { exchange(request, 1_048_576).getJSONObject("data") }
        catch (error: Exception) { invalidateToken(); throw error }
    }

    fun send(config: RelaySettings, actor: String, text: String, uuid: String, stillAllowed: () -> Boolean) {
        require(AccessPolicy.validOpenId(actor))
        val token = prepare(config)
        check(stillAllowed()) { "配置或授权已变化，稍后重新检查" }
        try {
            post("${apiBase(config)}/open-apis/im/v1/messages?receive_id_type=open_id", JSONObject()
                .put("receive_id", actor).put("msg_type", "interactive")
                .put("content", FeishuCards.bounded(text, language = config.botLanguage).toString())
                .put("uuid", uuid), token)
        } catch (error: Exception) {
            synchronized(this) { validUntil = 0 } // Expired/revoked tokens refresh before the next authorized retry.
            throw error
        }
    }
    private fun post(url: String, json: JSONObject, token: String? = null): JSONObject {
        val request = Request.Builder().url(url).post(json.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("User-Agent", "OpenSMS-Android/${BuildConfig.VERSION_NAME}").apply { token?.let { header("Authorization", "Bearer $it") } }.build()
        return exchange(request)
    }
    private fun exchange(request: Request, maxBytes: Long = 65_536): JSONObject {
        http.newCall(request).execute().use { response ->
            val source = response.body?.source() ?: throw IOException("飞书响应为空")
            source.request(maxBytes + 1); require(source.buffer.size <= maxBytes) { "飞书响应过大" }
            val value = runCatching { JSONObject(source.readUtf8()) }.getOrElse { throw IOException("飞书返回无效响应，HTTP ${response.code}") }
            val code = value.optInt("code", -1)
            if (!response.isSuccessful || code != 0) throw IOException("飞书接口 HTTP ${response.code} / code $code，请检查应用凭据、权限与发布状态")
            return value
        }
    }
}
