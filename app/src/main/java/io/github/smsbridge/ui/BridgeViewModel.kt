package io.github.smsbridge.ui

import android.app.Application
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.smsbridge.SmsBridgeApp
import io.github.smsbridge.access.*
import io.github.smsbridge.core.ConnectionMode
import io.github.smsbridge.core.ConnectionPolicy
import io.github.smsbridge.core.RelayRules
import io.github.smsbridge.data.*
import io.github.smsbridge.sms.ActiveSim
import io.github.smsbridge.sms.MonitorService
import io.github.smsbridge.sms.readActiveSims
import io.github.smsbridge.work.DeliveryScheduler
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.withLock

@OptIn(ExperimentalCoroutinesApi::class)
class BridgeViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SmsBridgeApp
    val settings = app.settings.flow
    val query = MutableStateFlow("")
    val filter = MutableStateFlow("")
    val busy = MutableStateFlow(false)
    val bridgeState = BotAccessService.state
    private val activeSims = MutableStateFlow<List<ActiveSim>?>(null)
    internal val sims = activeSims.asStateFlow()
    private var simRefresh: Job? = null
    private val directoryMutable = MutableStateFlow(DirectoryState())
    val directory = directoryMutable.asStateFlow()
    private var directoryJob: Job? = null
    val noticeSummary = app.database.notices().summary().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NoticeSummary())
    val stats = app.database.messages().stats().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MessageStats())
    val messages = combine(query, filter) { q, f -> q to f }.flatMapLatest { (q, f) -> app.database.messages().observe(q, f) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val events = Channel<String>(Channel.BUFFERED)
    val notices = events.receiveAsFlow()

    private fun action(block: suspend () -> Unit) {
        if (busy.value) return
        viewModelScope.launch {
            busy.value = true
            try { block() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { events.send(error.message?.take(180) ?: "操作失败，请稍后重试") }
            finally { busy.value = false }
        }
    }

    fun setMonitoring(enabled: Boolean) = action {
        withContext(Dispatchers.IO) {
            if (enabled) {
                val currentSims = readActiveSims(app)
                activeSims.value = currentSims
                check(currentSims == null || currentSims.any { it.subscriptionId == settings.value.monitoredSubscriptionId }) {
                    "所选 SIM 当前不可用，请在「设置」选择已启用的 SIM"
                }
            }
            check(app.setSmsMonitoring(enabled)) { "请先在「设置」选择要监听的 SIM" }
        }
        if (enabled) {
            try { ContextCompat.startForegroundService(app, Intent(app, MonitorService::class.java)) }
            catch (_: Exception) { events.send("系统限制了常驻通知，短信广播监听仍已开启；可返回应用后重试") }
            DeliveryScheduler.enqueue(app)
        } else { app.stopService(Intent(app, MonitorService::class.java)) }
    }

    internal fun refreshSims() {
        simRefresh?.cancel()
        simRefresh = viewModelScope.launch {
            activeSims.value = withContext(Dispatchers.IO) { readActiveSims(app) }
        }
    }

    internal fun selectSim(id: Int) = action {
        simRefresh?.cancel()
        withContext(Dispatchers.IO) {
            val list = readActiveSims(app)
            activeSims.value = list
            check(list?.any { it.subscriptionId == id } == true) { "这张 SIM 当前不可用，请刷新 SIM 列表" }
            app.routingLock.withLock {
                app.settings.update { current ->
                    check(!current.storageError) { "设置无法解密，请先恢复有效配置" }
                    current.copy(monitoredSubscriptionId = id)
                }
            }
        }
    }

    fun save(config: RelaySettings) = action {
        require(config.webhook.isBlank() || RelayRules.validWebhook(config.webhook)) { "请输入飞书或 Lark 官方 HTTPS Webhook 地址" }
        require(config.prefix.length <= 100 && config.deviceLabel.length <= 100) { "前缀和设备名称最多 100 字" }
        require(config.secret.length <= 512 && config.senderRule.length <= 200 && config.bodyRule.length <= 200) { "配置内容过长" }
        withContext(Dispatchers.IO) {
            app.settings.update { latest -> latest.copy(autoForward = config.autoForward, webhook = config.webhook,
                secret = config.secret, prefix = config.prefix, deviceLabel = config.deviceLabel, senderRule = config.senderRule,
                bodyRule = config.bodyRule, redactCodes = config.redactCodes) }
        }
        DeliveryScheduler.enqueue(app)
        events.send("设置已保存")
    }

    fun testConnection() = action {
        val config = settings.value
        require(RelayRules.validWebhook(config.webhook)) { "请先保存有效的机器人地址" }
        val result = app.feishu.send(config, "${config.prefix.ifBlank { "短信桥" }}\n连接测试成功\n设备：${config.deviceLabel}\n此消息不包含短信内容。")
        events.send(if (result.success) "测试消息已发送到机器人所在群" else result.description)
    }

    fun importHistory() = action {
        val count = withContext(Dispatchers.IO) { app.repository.importInbox() }
        events.send("已归档 $count 条新记录，未自动转发")
    }

    fun markRead(id: String) {
        viewModelScope.launch {
            try { withContext(Dispatchers.IO) { app.database.messages().markRead(id) } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { events.send("无法更新已读状态，请检查设备存储") }
        }
    }
    fun delete(id: String) = action {
        withContext(Dispatchers.IO) { app.database.messages().delete(id) }
        events.send("已删除本地副本；系统短信不受影响")
    }
    fun retry(id: String) = action {
        val queued = withContext(Dispatchers.IO) { app.repository.retry(id) }
        if (queued) { DeliveryScheduler.enqueue(app); events.send("已加入发送队列") }
        else events.send("记录状态已变化，请刷新查看")
    }
    fun resumeQueue() { DeliveryScheduler.enqueue(app) }

    fun saveBridge(config: RelaySettings) = action {
        BridgeSession.validateConfig(config)
        var identityChanged = false
        var reconnect = false
        withContext(Dispatchers.IO) {
            app.settings.update {
                identityChanged = it.bridgeAppId != config.bridgeAppId || it.bridgeTenant != config.bridgeTenant
                reconnect = identityChanged || it.botAppSecret != config.botAppSecret
                it.copy(botAppSecret = config.botAppSecret,
                    bridgeAppId = config.bridgeAppId, bridgeTenant = config.bridgeTenant,
                    users = if (identityChanged) emptyList() else it.users,
                    remoteSmsEnabled = if (identityChanged) false else it.remoteSmsEnabled,
                    noticeEpoch = if (identityChanged) it.noticeEpoch + 1 else it.noticeEpoch,
                    bridgeEnabled = if (reconnect) false else it.bridgeEnabled)
            }
        }
        if (identityChanged) closeDirectory()
        if (reconnect) app.stopService(Intent(app, BotAccessService::class.java))
        events.send(if (identityChanged) "应用或租户已保存，旧授权已清空；请添加用户后开启直连" else "应用凭据已加密保存；如有变更请恢复连接")
    }

    fun saveGrant(grant: FeishuUserGrant, origin: DirectoryIdentity? = null) = action {
        AccessPolicy.validate(grant)
        withContext(Dispatchers.IO) {
            app.settings.update { latest ->
                require(origin == null || origin.matches(latest)) { "应用或租户已变更，请重新选择联系人" }
                val users = latest.users.filterNot { it.openId == grant.openId } + grant
                require(users.size <= 200) { "最多配置200位用户" }
                latest.copy(users = users)
            }
        }
        events.send("用户角色已保存，后续查询与重试立即采用新权限")
    }

    fun removeGrant(openId: String) = action {
        withContext(Dispatchers.IO) { app.settings.update { it.copy(users = it.users.filterNot { user -> user.openId == openId }) } }
        events.send("已撤销该用户授权")
    }

    fun saveAutomation(notify: Boolean, heartbeat: Boolean, time: String) = action {
        io.github.smsbridge.notify.NoticePolicy.time(time)
        withContext(Dispatchers.IO) {
            app.settings.update { it.copy(notifyAdmins = notify, heartbeatEnabled = heartbeat, heartbeatTime = time) }
            if (!notify) app.database.notices().discard("sms")
            if (!heartbeat) app.database.notices().discard("heartbeat")
        }
        io.github.smsbridge.work.BotNoticeScheduler.scheduleDaily(app, true)
        io.github.smsbridge.work.BotNoticeScheduler.enqueue(app)
        events.send("管理员通知与心跳设置已保存")
    }
    fun setRemoteSmsEnabled(enabled: Boolean) = action {
        if (enabled) {
            require(settings.value.accessControlEnabled && !settings.value.storageError) { "请先选择长连接并恢复有效配置" }
            require(ContextCompat.checkSelfPermission(app, android.Manifest.permission.SEND_SMS) == android.content.pm.PackageManager.PERMISSION_GRANTED) { "未获得发送短信权限，功能保持关闭" }
        }
        withContext(Dispatchers.IO) { app.settings.update { it.copy(remoteSmsEnabled = enabled) } }
        events.send(if (enabled) "已允许管理员通过/send直接发送手机短信" else "管理员发短信已关闭")
    }

    fun setConnectionMode(mode: ConnectionMode) = action {
        var changed = false
        withContext(Dispatchers.IO) {
            app.deliveryLock.withLock {
                app.routingLock.withLock {
                    val current = app.settings.current
                    require(!current.storageError) { "请先恢复有效配置，再切换连接方式" }
                    if (current.connectionMode != mode) {
                        app.database.messages().archiveQueueForModeSwitch()
                        app.settings.update { ConnectionPolicy.switch(it, mode) }
                        changed = true
                    }
                }
            }
        }
        if (changed) app.stopService(Intent(app, BotAccessService::class.java))
        events.send(if (changed) "已切换为${mode.label}；旧队列已归档，连接与自动汇报保持暂停" else "当前已使用${mode.label}")
    }

    fun setBridgeEnabled(enabled: Boolean) = action {
        if (enabled) {
            val config = settings.value
            require(config.accessControlEnabled && !config.storageError) { "请先开启权限模式并恢复有效配置" }
            BridgeSession.validateConfig(config)
        }
        withContext(Dispatchers.IO) { app.settings.update { it.copy(bridgeEnabled = enabled) } }
        if (enabled) {
            try { ContextCompat.startForegroundService(app, Intent(app, BotAccessService::class.java)) }
            catch (_: Exception) {
                withContext(Dispatchers.IO) { app.settings.update { it.copy(bridgeEnabled = false) } }
                error("系统限制了权限服务启动，请在手机前台重试")
            }
        } else app.stopService(Intent(app, BotAccessService::class.java))
        io.github.smsbridge.work.BotNoticeScheduler.scheduleDaily(app, true)
        if (enabled) io.github.smsbridge.work.BotNoticeScheduler.enqueue(app)
    }

    fun openDirectory() {
        closeDirectory()
        directoryMutable.value = DirectoryState(identity = DirectoryIdentity.of(settings.value))
        refreshDirectory()
    }
    fun closeDirectory() {
        directoryJob?.cancel(); directoryJob = null; directoryMutable.value = DirectoryState()
    }
    private fun directoryAction(block: suspend (DirectoryState, RelaySettings) -> DirectoryState) {
        val initial = directoryMutable.value
        if (initial.loading || initial.identity == null) return
        val config = settings.value
        directoryMutable.value = initial.copy(loading = true, error = "")
        directoryJob = viewModelScope.launch {
            try {
                require(initial.identity.matches(config)) { "应用或租户已变更，请重新打开通讯录" }
                val result = block(initial, config)
                ensureActive()
                require(initial.identity.matches(settings.value)) { "应用或租户已变更，请重新打开通讯录" }
                directoryMutable.value = result.copy(loading = false, loaded = true, pages = result.pages + 1)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                ensureActive()
                directoryMutable.value = initial.copy(loading = false, error = error.message?.take(180) ?: "通讯录读取失败，请重试")
            }
        }
    }
    fun refreshDirectory() = directoryAction { old, config ->
        if (old.path.isEmpty()) {
            val page = app.bridge.directoryScopes(config, refresh = true)
            DirectoryState(identity = old.identity, departments = page.departments, members = page.members, groups = page.groupCount, scopeNext = page.next)
        } else {
            val id = old.path.last().id
            val departments = app.bridge.directoryDepartments(config, id)
            val members = app.bridge.directoryMembers(config, id)
            DirectoryState(identity = old.identity, path = old.path, departments = departments.items, members = members.items,
                departmentNext = departments.next, memberNext = members.next)
        }
    }
    fun enterDirectoryDepartment(department: DirectoryDepartment) {
        val old = directoryMutable.value
        if (old.loading || department !in old.departments || old.path.size >= 32) return
        directoryMutable.value = DirectoryState(identity = old.identity, path = old.path + department)
        refreshDirectory()
    }
    fun directoryBack() {
        val old = directoryMutable.value
        if (old.loading || old.path.isEmpty()) return
        directoryMutable.value = DirectoryState(identity = old.identity, path = old.path.dropLast(1))
        refreshDirectory()
    }
    fun moreDirectoryScope() = directoryAction { old, config ->
        check(old.scopeNext.isNotEmpty() && old.pages < 100 && old.members.size < 1000 && old.departments.size < 1000)
        val page = app.bridge.directoryScopes(config, old.scopeNext)
        old.copy(departments = (old.departments + page.departments).distinctBy { it.id }.take(1000),
            members = (old.members + page.members).distinctBy { it.openId }.take(1000), groups = old.groups + page.groupCount, scopeNext = page.next)
    }
    fun moreDirectoryMembers() = directoryAction { old, config ->
        check(old.memberNext.isNotEmpty() && old.pages < 100 && old.members.size < 1000)
        val page = app.bridge.directoryMembers(config, old.path.last().id, old.memberNext)
        old.copy(members = (old.members + page.items).distinctBy { it.openId }.take(1000), memberNext = page.next)
    }
    fun moreDirectoryDepartments() = directoryAction { old, config ->
        check(old.departmentNext.isNotEmpty() && old.pages < 100 && old.departments.size < 1000)
        val page = app.bridge.directoryDepartments(config, old.path.last().id, old.departmentNext)
        old.copy(departments = (old.departments + page.items).distinctBy { it.id }.take(1000), departmentNext = page.next)
    }

    fun testBridge() = action { events.send(app.bridge.test()) }
}
