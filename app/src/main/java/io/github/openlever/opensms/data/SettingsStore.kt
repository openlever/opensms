package io.github.openlever.opensms.data

import io.github.openlever.opensms.core.BotLanguage
import io.github.openlever.opensms.core.ConnectionMode
import io.github.openlever.opensms.core.FeishuRegion
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import org.json.JSONArray
import io.github.openlever.opensms.access.FeishuRole
import io.github.openlever.opensms.access.FeishuUserGrant
import io.github.openlever.opensms.sms.SmsSubscription
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class RelaySettings(
    val monitoring: Boolean = false,
    val autoForward: Boolean = true,
    val webhook: String = "",
    val secret: String = "",
    val prefix: String = "OpenSMS",
    val deviceLabel: String = "Android Device",
    val senderRule: String = "",
    val bodyRule: String = "",
    val redactCodes: Boolean = true,
    val storageError: Boolean = false,
    val accessControlEnabled: Boolean = true,
    val bridgeEnabled: Boolean = false,
    val botAppSecret: String = "",
    val bridgeAppId: String = "",
    val bridgeTenant: String = "",
    val bridgeRegion: FeishuRegion = FeishuRegion.FEISHU_CN,
    val botLanguage: BotLanguage = BotLanguage.ZH,
    val users: List<FeishuUserGrant> = emptyList(),
    val notifyAdmins: Boolean = true,
    val heartbeatEnabled: Boolean = true,
    val heartbeatTime: String = "09:00",
    val remoteSmsEnabled: Boolean = false,
    val noticeEpoch: Long = 0,
    val monitoredSubscriptionId: Int? = null,

) {
    // Keep the existing encrypted flag as the single source of truth for upgrade compatibility.
    val connectionMode: ConnectionMode get() = if (accessControlEnabled) ConnectionMode.APP_LONG_CONNECTION else ConnectionMode.GROUP_WEBHOOK
}

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("relay_settings", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(load())
    val flow = mutable.asStateFlow()
    val current: RelaySettings get() = mutable.value

    @Synchronized
    fun update(transform: (RelaySettings) -> RelaySettings) = save(transform(current))

    @Synchronized
    fun save(value: RelaySettings) {
        val clean = value.copy(storageError = false)
        val json = JSONObject().apply {
            put("monitoring", clean.monitoring); put("autoForward", clean.autoForward)
            put("monitoredSubscriptionId", clean.monitoredSubscriptionId)
            put("webhook", clean.webhook); put("secret", clean.secret)
            put("prefix", clean.prefix); put("deviceLabel", clean.deviceLabel)
            put("senderRule", clean.senderRule); put("bodyRule", clean.bodyRule)
            put("redactCodes", clean.redactCodes)
            put("accessControlEnabled", clean.accessControlEnabled); put("bridgeEnabled", clean.bridgeEnabled)
            put("botAppSecret", clean.botAppSecret)
            put("bridgeAppId", clean.bridgeAppId); put("bridgeTenant", clean.bridgeTenant)
            put("bridgeRegion", clean.bridgeRegion.name); put("botLanguage", clean.botLanguage.name)
            put("notifyAdmins", clean.notifyAdmins); put("heartbeatEnabled", clean.heartbeatEnabled)
            put("heartbeatTime", clean.heartbeatTime); put("remoteSmsEnabled", clean.remoteSmsEnabled)
            put("noticeEpoch", clean.noticeEpoch)
            put("users", JSONArray().apply { clean.users.forEach { user -> put(JSONObject().apply {
                put("openId", user.openId); put("name", user.name); put("role", user.role.name)
                put("titlePattern", user.titlePattern); put("bodyPattern", user.bodyPattern); put("enabled", user.enabled)
            }) } })
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encoded = Base64.encodeToString(cipher.iv + cipher.doFinal(json.toString().toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        check(prefs.edit().putString("encrypted", encoded).commit()) { "无法保存设置" }
        mutable.value = clean
    }

    private fun load(): RelaySettings {
        val stored = prefs.getString("encrypted", null) ?: return RelaySettings()
        return runCatching {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            val json = JSONObject(String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8))
            val monitoredSubscriptionId = SmsSubscription.specificId(json.opt("monitoredSubscriptionId"))
            RelaySettings(
                monitoring = monitoredSubscriptionId != null && json.optBoolean("monitoring"),
                monitoredSubscriptionId = monitoredSubscriptionId,
                autoForward = json.optBoolean("autoForward", true),
                webhook = json.optString("webhook"), secret = json.optString("secret"),
                prefix = json.optString("prefix", "短信桥"), deviceLabel = json.optString("deviceLabel", "我的安卓设备"),
                senderRule = json.optString("senderRule"), bodyRule = json.optString("bodyRule"),
                redactCodes = json.optBoolean("redactCodes", true),
                accessControlEnabled = json.optBoolean("accessControlEnabled", true),
                bridgeEnabled = json.optBoolean("bridgeEnabled", false) && json.optString("botAppSecret").isNotBlank(),
                botAppSecret = json.optString("botAppSecret"), bridgeAppId = json.optString("bridgeAppId"),
                bridgeTenant = json.optString("bridgeTenant"),
                bridgeRegion = FeishuRegion.fromStored(json.optString("bridgeRegion")),
                botLanguage = BotLanguage.fromStored(json.optString("botLanguage")),
                notifyAdmins = json.optBoolean("notifyAdmins", true), heartbeatEnabled = json.optBoolean("heartbeatEnabled", true),
                heartbeatTime = json.optString("heartbeatTime", "09:00"), remoteSmsEnabled = json.optBoolean("remoteSmsEnabled", false),
                noticeEpoch = json.optLong("noticeEpoch", 0),
                users = (json.optJSONArray("users") ?: JSONArray()).let { rows -> (0 until rows.length()).map { index ->
                    val user = rows.getJSONObject(index)
                    FeishuUserGrant(user.getString("openId"), user.optString("name"), FeishuRole.valueOf(user.getString("role")),
                        user.optString("titlePattern"), user.optString("bodyPattern"), user.optBoolean("enabled", true))
                } },
            )
        }.getOrElse { RelaySettings(storageError = true) }
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    companion object { private const val ALIAS = "opensms_settings_v1" }
}
