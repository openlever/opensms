package io.github.openlever.opensms.access

import io.github.openlever.opensms.OpenSmsApp
import io.github.openlever.opensms.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

/** Phone-direct Feishu session. v1.1's external bridge is no longer used by the APK. */
class BridgeSession(private val app: OpenSmsApp) {
    private val api = FeishuDirectApi()
    private val directory = FeishuDirectory(api)

    suspend fun directoryScopes(config: RelaySettings, cursor: String = "", refresh: Boolean = false) = withContext(Dispatchers.IO) {
        validateConfig(config)
        if (refresh) directory.refresh()
        directory.scopes(config, cursor)
    }
    suspend fun directoryMembers(config: RelaySettings, departmentId: String, cursor: String = "") = withContext(Dispatchers.IO) {
        validateConfig(config); directory.members(config, departmentId, cursor)
    }
    suspend fun directoryDepartments(config: RelaySettings, departmentId: String, cursor: String = "") = withContext(Dispatchers.IO) {
        validateConfig(config); directory.departments(config, departmentId, cursor)
    }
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
        val changed = app.setSmsMonitoring(enabled)
        if (!enabled) app.stopService(android.content.Intent(app, io.github.openlever.opensms.sms.MonitorService::class.java))
        changed
    }, outgoing = { command ->
        val prior = app.database.commands().get(command.id)
        if (command.kind == "send" && prior?.outcome?.isNotBlank() == true) prior.outcome
        else {
            val result = app.outgoing.execute(command)
            // Rejected requests keep only a generic error so reply retries need no SMS body.
            if (command.kind == "send" && app.database.outgoing().byCommand(command.id) == null)
                app.database.commands().update(command.id, "executed", result)
            result
        }
    })
    private val store = object : DirectCommandStore {
        private val dao get() = app.database.commands()
        override suspend fun insert(value: CommandReceipt) { dao.insert(value) }
        override suspend fun pending(appId: String, now: Long, since: Long) = dao.pending(appId, now, since)
        override suspend fun count(actor: String, since: Long) = dao.recentCount(actor, since)
        override suspend fun totalCount(since: Long) = dao.totalRecentCount(since)
        override suspend fun update(id: String, state: String) {
            // Preserve only the generic idempotent mutation receipt; never persist query replies.
            dao.update(id, state, dao.get(id)?.outcome.orEmpty())
        }
        override suspend fun redact(id: String) = dao.redact(id)
        override suspend fun attempted(id: String, retryAt: Long) = dao.attempted(id, retryAt)
        override suspend fun prune(cutoff: Long) = dao.prune(cutoff)
    }
    private val router = DirectCommandRouter({ app.settings.current }, store, processor::execute,
        { api.prepare(it); Unit }, { config, actor, text, id, guard -> api.send(config, actor, text, id, guard) })

    suspend fun test(config: RelaySettings = app.settings.current): String = withContext(Dispatchers.IO) {
        validateConfig(config)
        api.prepare(config); api.endpoint(config)
        "应用鉴权及长连接地址获取成功。开启直连后，先私聊 /whoami；已授权用户发送 /test 验证完整链路。"
    }

    suspend fun run(state: (String) -> Unit): Unit = coroutineScope {
        launch {
            while (isActive) {
                try { app.notifier.tick() }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { /* Persisted notice queue will retry. */ }
                delay(30_000)
            }
        }
        launch {
            while (isActive) {
                try { router.deliver() }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { state("命令队列暂不可用，稍后自动重试") }
                delay(1_000)
            }
        }
        var retry = 2_000L
        while (isActive) {
            val current = app.settings.current
            if (!current.accessControlEnabled || !current.bridgeEnabled || current.storageError) break
            try {
                validateConfig(current)
                state("正在连接飞书…")
                val endpoint = api.endpoint(current)
                if (!sameConnection(current)) continue
                FeishuSocket(api.http).run(endpoint, {
                    retry = 2_000L
                    state(if (app.settings.current.bridgeTenant.isEmpty()) "飞书已直连；先私聊 /whoami，再绑定租户与添加用户" else "飞书已直连，等待私聊命令")
                }) { payload -> if (sameConnection(current)) router.receive(payload) }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                state("直连暂不可用，${retry / 1000}秒后重试；请检查网络、凭据与事件长连接设置")
                delay(retry + kotlin.random.Random.nextLong(500)); retry = (retry * 2).coerceAtMost(60_000)
            }
        }
        coroutineContext.cancelChildren()
    }
    private fun sameConnection(config: RelaySettings): Boolean {
        val current = app.settings.current
        return current.bridgeEnabled && current.accessControlEnabled && !current.storageError &&
            current.bridgeRegion == config.bridgeRegion &&
            current.bridgeAppId == config.bridgeAppId && current.botAppSecret == config.botAppSecret
    }
    companion object {
        fun validateConfig(config: RelaySettings) {
            require(Regex("cli_[A-Za-z0-9]{8,80}").matches(config.bridgeAppId)) { "请输入有效的飞书 App ID" }
            require(config.botAppSecret.length in 16..512 && config.botAppSecret.none { it.isWhitespace() || it.isISOControl() }) { "请输入有效的飞书 App Secret（至少16位，不含空格）" }
            require(config.bridgeTenant.length <= 128 && config.bridgeTenant.none { it.isWhitespace() || it.isISOControl() }) { "tenant_key 格式无效；首次获取身份时可留空" }
        }
    }
}
