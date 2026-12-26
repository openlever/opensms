package io.github.openlever.opensms.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.openlever.opensms.OpenSmsApp
import io.github.openlever.opensms.R
import io.github.openlever.opensms.access.*
import io.github.openlever.opensms.core.BotLanguage
import io.github.openlever.opensms.core.ConnectionMode
import io.github.openlever.opensms.core.ConnectionPolicy
import io.github.openlever.opensms.core.RelayRules
import io.github.openlever.opensms.data.*
import io.github.openlever.opensms.sms.ActiveSim
import io.github.openlever.opensms.sms.MonitorService
import io.github.openlever.opensms.sms.readActiveSims
import io.github.openlever.opensms.work.DeliveryScheduler
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.withLock

@OptIn(ExperimentalCoroutinesApi::class)
class BridgeViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as OpenSmsApp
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

    private fun localizedApp(): Context = AppLocale.wrap(app)
    private fun str(@StringRes id: Int, vararg args: Any): String =
        if (args.isEmpty()) localizedApp().getString(id) else localizedApp().getString(id, *args)

    private fun action(block: suspend () -> Unit) {
        if (busy.value) return
        viewModelScope.launch {
            busy.value = true
            try { block() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                events.send(localizeBackendMessage(localizedApp(), error.message).take(180))
            }
            finally { busy.value = false }
        }
    }

    fun setMonitoring(enabled: Boolean) = action {
        withContext(Dispatchers.IO) {
            if (enabled) {
                val currentSims = readActiveSims(app)
                activeSims.value = currentSims
                check(currentSims == null || currentSims.any { it.subscriptionId == settings.value.monitoredSubscriptionId }) {
                    str(R.string.err_sim_unavailable_settings)
                }
            }
            check(app.setSmsMonitoring(enabled)) { str(R.string.err_select_sim_first) }
        }
        if (enabled) {
            try { ContextCompat.startForegroundService(app, Intent(app, MonitorService::class.java)) }
            catch (_: Exception) { events.send(str(R.string.notice_fgs_restricted)) }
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
            check(list?.any { it.subscriptionId == id } == true) { str(R.string.err_sim_refresh) }
            app.routingLock.withLock {
                app.settings.update { current ->
                    check(!current.storageError) { str(R.string.err_settings_corrupt) }
                    current.copy(monitoredSubscriptionId = id)
                }
            }
        }
    }

    fun save(config: RelaySettings) = action {
        require(config.webhook.isBlank() || RelayRules.validWebhook(config.webhook)) { str(R.string.err_webhook_url_invalid) }
        require(config.prefix.length <= 100 && config.deviceLabel.length <= 100) { str(R.string.err_prefix_device_too_long) }
        require(config.secret.length <= 512 && config.senderRule.length <= 200 && config.bodyRule.length <= 200) { str(R.string.err_config_too_long) }
        withContext(Dispatchers.IO) {
            app.settings.update { latest -> latest.copy(autoForward = config.autoForward, webhook = config.webhook,
                secret = config.secret, prefix = config.prefix, deviceLabel = config.deviceLabel, senderRule = config.senderRule,
                bodyRule = config.bodyRule, redactCodes = config.redactCodes) }
        }
        DeliveryScheduler.enqueue(app)
        events.send(str(R.string.notice_settings_saved))
    }

    fun testConnection() = action {
        val config = settings.value
        require(RelayRules.validWebhook(config.webhook)) { str(R.string.err_save_valid_webhook) }
        val payload = str(R.string.webhook_test_message, config.prefix.ifBlank { str(R.string.app_name) }, config.deviceLabel)
        val result = app.feishu.send(config, payload)
        events.send(if (result.success) str(R.string.notice_webhook_test_sent) else localizeBackendMessage(localizedApp(), result.description))
    }

    fun importHistory() = action {
        val count = withContext(Dispatchers.IO) { app.repository.importInbox() }
        events.send(str(R.string.notice_import_done, count))
    }

    fun markRead(id: String) {
        viewModelScope.launch {
            try { withContext(Dispatchers.IO) { app.database.messages().markRead(id) } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { events.send(str(R.string.err_mark_read_failed)) }
        }
    }
    fun delete(id: String) = action {
        withContext(Dispatchers.IO) { app.database.messages().delete(id) }
        events.send(str(R.string.notice_deleted_local))
    }
    fun retry(id: String) = action {
        val queued = withContext(Dispatchers.IO) { app.repository.retry(id) }
        if (queued) { DeliveryScheduler.enqueue(app); events.send(str(R.string.notice_retry_queued)) }
        else events.send(str(R.string.notice_record_changed))
    }
    fun resumeQueue() { DeliveryScheduler.enqueue(app) }

    fun saveBridge(config: RelaySettings) = action {
        BridgeSession.validateConfig(config)
        var identityChanged = false
        var reconnect = false
        withContext(Dispatchers.IO) {
            app.settings.update {
                identityChanged = it.bridgeRegion != config.bridgeRegion ||
                    it.bridgeAppId != config.bridgeAppId ||
                    it.bridgeTenant != config.bridgeTenant
                reconnect = identityChanged || it.botAppSecret != config.botAppSecret
                it.copy(
                    botAppSecret = config.botAppSecret,
                    bridgeAppId = config.bridgeAppId,
                    bridgeTenant = config.bridgeTenant,
                    bridgeRegion = config.bridgeRegion,
                    users = if (identityChanged) emptyList() else it.users,
                    remoteSmsEnabled = if (identityChanged) false else it.remoteSmsEnabled,
                    noticeEpoch = if (identityChanged) it.noticeEpoch + 1 else it.noticeEpoch,
                    bridgeEnabled = if (reconnect) false else it.bridgeEnabled,
                )
            }
        }
        if (identityChanged) closeDirectory()
        if (reconnect) app.stopService(Intent(app, BotAccessService::class.java))
        events.send(str(if (identityChanged) R.string.notice_bridge_identity_saved else R.string.notice_bridge_creds_saved))
    }

    fun setBotLanguage(language: BotLanguage) = action {
        if (settings.value.botLanguage == language) return@action
        withContext(Dispatchers.IO) {
            app.settings.update { it.copy(botLanguage = language) }
        }
        events.send(str(R.string.notice_bot_language_saved))
    }

    fun saveGrant(grant: FeishuUserGrant, origin: DirectoryIdentity? = null) = action {
        AccessPolicy.validate(grant)
        withContext(Dispatchers.IO) {
            app.settings.update { latest ->
                require(origin == null || origin.matches(latest)) { str(R.string.err_directory_identity_changed) }
                val users = latest.users.filterNot { it.openId == grant.openId } + grant
                require(users.size <= 200) { str(R.string.err_max_users) }
                latest.copy(users = users)
            }
        }
        events.send(str(R.string.notice_grant_saved))
    }

    fun removeGrant(openId: String) = action {
        withContext(Dispatchers.IO) { app.settings.update { it.copy(users = it.users.filterNot { user -> user.openId == openId }) } }
        events.send(str(R.string.notice_grant_removed))
    }

    fun saveAutomation(notify: Boolean, heartbeat: Boolean, time: String) = action {
        io.github.openlever.opensms.notify.NoticePolicy.time(time)
        withContext(Dispatchers.IO) {
            app.settings.update { it.copy(notifyAdmins = notify, heartbeatEnabled = heartbeat, heartbeatTime = time) }
            if (!notify) app.database.notices().discard("sms")
            if (!heartbeat) app.database.notices().discard("heartbeat")
        }
        io.github.openlever.opensms.work.BotNoticeScheduler.scheduleDaily(app, true)
        io.github.openlever.opensms.work.BotNoticeScheduler.enqueue(app)
        events.send(str(R.string.notice_automation_saved))
    }
    fun setRemoteSmsEnabled(enabled: Boolean) = action {
        if (enabled) {
            require(settings.value.accessControlEnabled && !settings.value.storageError) { str(R.string.err_remote_sms_needs_link) }
            require(ContextCompat.checkSelfPermission(app, android.Manifest.permission.SEND_SMS) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                str(R.string.err_send_sms_denied)
            }
        }
        withContext(Dispatchers.IO) { app.settings.update { it.copy(remoteSmsEnabled = enabled) } }
        events.send(str(if (enabled) R.string.notice_remote_sms_on else R.string.notice_remote_sms_off))
    }

    fun setConnectionMode(mode: ConnectionMode) = action {
        var changed = false
        withContext(Dispatchers.IO) {
            app.deliveryLock.withLock {
                app.routingLock.withLock {
                    val current = app.settings.current
                    require(!current.storageError) { str(R.string.err_restore_before_switch) }
                    if (current.connectionMode != mode) {
                        app.database.messages().archiveQueueForModeSwitch()
                        app.settings.update { ConnectionPolicy.switch(it, mode) }
                        changed = true
                    }
                }
            }
        }
        if (changed) app.stopService(Intent(app, BotAccessService::class.java))
        val modeLabel = mode.localizedLabel(localizedApp())
        events.send(str(if (changed) R.string.notice_mode_switched else R.string.notice_mode_unchanged, modeLabel))
    }

    fun setBridgeEnabled(enabled: Boolean) = action {
        if (enabled) {
            val config = settings.value
            require(config.accessControlEnabled && !config.storageError) { str(R.string.err_bridge_enable_precheck) }
            BridgeSession.validateConfig(config)
        }
        withContext(Dispatchers.IO) { app.settings.update { it.copy(bridgeEnabled = enabled) } }
        if (enabled) {
            try { ContextCompat.startForegroundService(app, Intent(app, BotAccessService::class.java)) }
            catch (_: Exception) {
                withContext(Dispatchers.IO) { app.settings.update { it.copy(bridgeEnabled = false) } }
                error(str(R.string.err_bridge_fgs_restricted))
            }
        } else app.stopService(Intent(app, BotAccessService::class.java))
        io.github.openlever.opensms.work.BotNoticeScheduler.scheduleDaily(app, true)
        if (enabled) io.github.openlever.opensms.work.BotNoticeScheduler.enqueue(app)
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
                require(initial.identity.matches(config)) { str(R.string.err_directory_reopen) }
                val result = block(initial, config)
                ensureActive()
                require(initial.identity.matches(settings.value)) { str(R.string.err_directory_reopen) }
                directoryMutable.value = result.copy(loading = false, loaded = true, pages = result.pages + 1)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                ensureActive()
                val ctx = localizedApp()
                val msg = if (error.message.isNullOrBlank()) ctx.getString(R.string.err_directory_load_failed)
                else localizeBackendMessage(ctx, error.message).take(180)
                directoryMutable.value = initial.copy(loading = false, error = msg)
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

    fun testBridge() = action { events.send(localizeBackendMessage(localizedApp(), app.bridge.test())) }
}
