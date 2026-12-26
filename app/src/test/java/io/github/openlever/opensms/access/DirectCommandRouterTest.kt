package io.github.openlever.opensms.access

import io.github.openlever.opensms.core.BotLanguage
import io.github.openlever.opensms.data.*
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DirectCommandRouterTest {
    private var now = 2_000_000_000_000L
    private val user = FeishuUserGrant("ou_actor0001", role = FeishuRole.NORMAL)
    private var config = RelaySettings(bridgeAppId = "cli_example00001", bridgeTenant = "tenant1", bridgeEnabled = true, users = listOf(user))
    private val store = FakeStore()
    private val sent = mutableListOf<Pair<String, String>>()
    private var fail = false
    private var prepareAction: () -> Unit = {}
    private val router = DirectCommandRouter({ config }, store, { command ->
        if (config.users.any { it.openId == command.actorId }) "sensitive SMS" else "未授权"
    }, { prepareAction() }, { _, actor, text, _, guard -> check(guard()); if (fail) error("offline"); sent += actor to text }, { now })

    private fun event(text: String = "/sms", id: String = "om_message0001", at: Long = now): JSONObject = JSONObject()
        .put("schema", "2.0").put("header", JSONObject().put("app_id", config.bridgeAppId).put("tenant_key", "tenant1").put("event_type", "im.message.receive_v1"))
        .put("event", JSONObject().put("sender", JSONObject().put("sender_type", "user").put("tenant_key", "tenant1").put("sender_id", JSONObject().put("open_id", user.openId)))
            .put("message", JSONObject().put("message_id", id).put("create_time", "$at").put("chat_type", "p2p").put("message_type", "text").put("content", JSONObject().put("text", text).toString())))
    private fun JSONObject.bytes() = toString().toByteArray()

    @Test fun firstUseAllowsSelfIdentityButNoSmsUntilTenantIsBound() = runTest {
        config = config.copy(bridgeTenant = "", users = emptyList())
        router.receive(event("/sms").bytes()); assertTrue(store.rows.isEmpty())
        router.receive(event("/whoami").bytes()); router.deliver()
        assertEquals(1, sent.size); assertEquals(user.openId, sent[0].first)
        assertTrue(sent[0].second.contains(user.openId)); assertTrue(sent[0].second.contains("tenant1"))
        assertFalse(sent[0].second.contains("sensitive"))
    }
    @Test fun onlyMatchingApplicationTenantAndRealPrivateTextSenderAreAccepted() = runTest {
        val variants = listOf<JSONObject.() -> Unit>(
            { getJSONObject("header").put("app_id", "cli_other00001") },
            { getJSONObject("header").put("tenant_key", "tenant2") },
            { getJSONObject("event").getJSONObject("sender").put("sender_type", "app") },
            { getJSONObject("event").getJSONObject("sender").put("tenant_key", "tenant2") },
            { getJSONObject("event").getJSONObject("message").put("chat_type", "group") },
            { getJSONObject("event").getJSONObject("message").put("message_type", "image") },
        )
        for (change in variants) router.receive(event().apply(change).bytes())
        router.receive(event(at = now - 300_001).bytes()); router.receive(event(at = now + 30_001).bytes())
        assertTrue(store.rows.isEmpty())
        router.receive(event().bytes()); router.deliver(); assertEquals(1, sent.size)
    }
    @Test fun sdkRedeliveryAndReplyRetryRemainIdempotent() = runTest {
        val payload = event().bytes()
        router.receive(payload); router.receive(payload); assertEquals(1, store.rows.size)
        router.deliver(); router.receive(payload); router.deliver()
        assertEquals(1, sent.size); assertEquals("posted", store.rows.values.single().state)
    }
    @Test fun offlineReplyIsRegeneratedAfterRevocationAndNoSmsBodyIsPersisted() = runTest {
        router.receive(event().bytes()); fail = true; router.deliver()
        assertEquals(1, store.rows.values.single().attempts)
        assertEquals("", store.rows.values.single().outcome)
        config = config.copy(users = emptyList()); now += 3_000; fail = false; router.deliver()
        assertEquals(listOf(user.openId to "未授权"), sent)
    }
    @Test fun policyChangeDuringTokenFetchPreventsStaleReply() = runTest {
        router.receive(event().bytes())
        prepareAction = { config = config.copy(users = emptyList()) }
        router.deliver(); assertTrue(sent.isEmpty())
        prepareAction = {}; now += 3_000; router.deliver(); assertEquals("未授权", sent.single().second)
    }
    @Test fun queuedCommandsCannotCrossApplicationOrTenantAndExpireAfterFiveMinutes() = runTest {
        router.receive(event().bytes()); config = config.copy(bridgeAppId = "cli_other00001"); router.deliver()
        assertTrue(sent.isEmpty())
        config = config.copy(bridgeAppId = "cli_example00001", bridgeTenant = "tenant2"); router.deliver()
        assertEquals("discarded", store.rows.values.single().state)
        config = config.copy(bridgeTenant = "tenant1"); router.receive(event(id = "om_message0002").bytes())
        now += 300_001; router.deliver(); assertTrue(sent.isEmpty())
    }
    @Test fun attemptsAndPerActorRateAreBounded() = runTest {
        repeat(15) { router.receive(event(id = "om_message${1000 + it}").bytes()) }
        assertEquals(12, store.rows.size)
        fail = true
        repeat(20) { router.deliver(); now = store.rows.values.filter { it.attempts < 8 }.minOfOrNull { it.nextAttemptAt }?.coerceAtLeast(now + 1) ?: now + 1 }
        assertTrue(store.rows.values.any { it.attempts == 8 })
        assertTrue(store.rows.values.all { it.attempts <= 8 }); assertTrue(sent.isEmpty())
    }
    @Test fun englishBotLanguageFormatsSelfCommandsInEnglish() = runTest {
        config = config.copy(botLanguage = BotLanguage.EN)
        router.receive(event("/whoami", id = "om_en_whoami01").bytes())
        router.receive(event("/help", id = "om_en_help0001").bytes())
        router.deliver()
        assertEquals(2, sent.size)
        assertTrue(sent[0].second.contains("open_id: ${user.openId}"))
        assertTrue(sent[1].second.contains("Admins also have"))
    }
    private class FakeStore : DirectCommandStore {
        val rows = linkedMapOf<String, CommandReceipt>()
        override suspend fun insert(value: CommandReceipt) { rows.putIfAbsent(value.requestId, value) }
        override suspend fun pending(appId: String, now: Long, since: Long) = rows.values.filter { it.originAppId == appId && it.state in setOf("received", "executing", "executed") && it.attempts < 8 && it.nextAttemptAt <= now && it.createdAt >= since }.take(10)
        override suspend fun count(actor: String, since: Long) = rows.values.count { it.actorId == actor && it.createdAt >= since }
        override suspend fun totalCount(since: Long) = rows.values.count { it.createdAt >= since }
        override suspend fun update(id: String, state: String) { rows[id] = rows.getValue(id).copy(state = state) }
        override suspend fun attempted(id: String, retryAt: Long) { val old = rows.getValue(id); rows[id] = old.copy(attempts = old.attempts + 1, nextAttemptAt = retryAt) }
        override suspend fun prune(cutoff: Long) { rows.entries.removeAll { it.value.createdAt < cutoff } }
    }
}
