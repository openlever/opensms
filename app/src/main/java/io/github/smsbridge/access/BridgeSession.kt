package io.github.smsbridge.access

import io.github.smsbridge.SmsBridgeApp
import io.github.smsbridge.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class BridgeSession(private val app: SmsBridgeApp) {
    private val lock = Mutex()
    private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS).callTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build()
    private val adapter = object : AccessData {
        private val dao get() = app.database.messages()
        override suspend fun recent(since: Long, now: Long) = dao.recent(since, now)
        override suspend fun history(query: String, limit: Int, offset: Int) = dao.history(query, limit, offset)
        override suspend fun find(prefix: String) = dao.findByPrefix(prefix)
        override suspend fun stats() = dao.stats().first()
        override suspend fun delete(id: String) = dao.delete(id)
        override suspend fun receipt(id: String) = app.database.commands().get(id)
        override suspend fun updateReceipt(id: String, state: String, outcome: String) = app.database.commands().update(id, state, outcome)
    }
    private val processor = CommandProcessor({ app.settings.current }, adapter, { enabled ->
        // Remote commands change reception state; never launch an FGS from a background command.
        app.settings.update { it.copy(monitoring = enabled) }
        if (!enabled) app.stopService(android.content.Intent(app, io.github.smsbridge.sms.MonitorService::class.java))
    })

    suspend fun test(config: RelaySettings = app.settings.current): String = withContext(Dispatchers.IO) {
        validateConfig(config)
        val json = exchange(config, "/v1/health")
        verifyIdentity(config, json)
        "已连接权限服务。请由已授权用户私聊机器人发送 /test 验证完整链路。"
    }

    suspend fun sync(): Unit = lock.withLock {
        withContext(Dispatchers.IO) {
            val config = app.settings.current
            if (!config.accessControlEnabled || !config.bridgeEnabled || config.storageError) return@withContext
            validateConfig(config)
            val response = exchange(config, "/v1/commands")
            verifyIdentity(config, response)
            val commands = response.getJSONArray("commands")
            require(commands.length() <= 10) { "服务端命令批次过大" }
            for (index in 0 until commands.length()) {
                currentCoroutineContext().ensureActive()
                if (!samePolicy(config)) break
                val value = commands.getJSONObject(index)
                val command = RemoteCommand(value.getString("request_id"), value.getString("actor_id"), value.getString("command"),
                    value.optString("argument"), value.getLong("created_at"))
                require(Regex("[a-f0-9-]{36}").matches(command.id) && AccessPolicy.validOpenId(command.actorId)) { "命令身份格式错误" }
                require(command.kind.length <= 30 && command.argument.length <= 1000) { "命令内容过长" }
                val receipts = app.database.commands()
                receipts.insert(CommandReceipt(command.id, command.actorId, command.kind, command.argument, System.currentTimeMillis()))
                val receipt = receipts.get(command.id) ?: error("无法保存命令记录")
                require(receipt.actorId == command.actorId && receipt.kind == command.kind && receipt.argument == command.argument) { "命令ID被重复用于不同请求" }
                val reply = processor.execute(command)
                currentCoroutineContext().ensureActive()
                if (!samePolicy(config)) break
                val ack = exchange(config, "/v1/results", JSONObject().put("request_id", command.id).put("text", reply))
                check(ack.optBoolean("ok")) { "飞书回复尚未确认，稍后重新检查权限后重试" }
                val outcome = receipts.get(command.id)?.outcome.orEmpty()
                receipts.update(command.id, "posted", outcome)
            }
            app.database.commands().prune(System.currentTimeMillis() - 30L * 24 * 60 * 60_000)
        }
    }

    private fun samePolicy(config: RelaySettings) = app.settings.current.copy(monitoring = config.monitoring) == config

    private fun exchange(config: RelaySettings, path: String, body: JSONObject? = null): JSONObject {
        val builder = Request.Builder().url(config.bridgeUrl.trimEnd('/') + path)
            .header("Authorization", "Bearer ${config.bridgeToken}")
        if (body != null) builder.post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        http.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("权限服务 HTTP ${response.code}，请检查配置或等待重试")
            val source = response.body?.source() ?: throw IOException("权限服务响应为空")
            source.request(65_537)
            require(source.buffer.size <= 65_536) { "权限服务响应过大" }
            return JSONObject(source.readUtf8())
        }
    }

    companion object {
        fun validateConfig(config: RelaySettings) {
            require(AccessPolicy.validBridgeUrl(config.bridgeUrl)) { "请输入权限服务的 HTTPS 根地址" }
            require(Regex("[A-Za-z0-9_-]{32,128}").matches(config.bridgeToken)) { "设备配对令牌须为32–128位字母、数字、下划线或短横线" }
            require(Regex("cli_[A-Za-z0-9]{8,80}").matches(config.bridgeAppId)) { "请输入有效的飞书 App ID" }
            require(config.bridgeTenant.isNotBlank() && config.bridgeTenant.length <= 128) { "请填写 tenant_key" }
        }
        private fun verifyIdentity(config: RelaySettings, json: JSONObject) {
            require(json.optString("app_id") == config.bridgeAppId && json.optString("tenant_key") == config.bridgeTenant) {
                "服务端应用或租户与手机配对配置不一致，已拒绝处理"
            }
        }
    }
}
