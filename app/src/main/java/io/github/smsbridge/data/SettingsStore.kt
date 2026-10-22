package io.github.smsbridge.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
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
    val prefix: String = "短信桥",
    val deviceLabel: String = "我的安卓设备",
    val senderRule: String = "",
    val bodyRule: String = "",
    val redactCodes: Boolean = true,
    val storageError: Boolean = false,
)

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
            put("webhook", clean.webhook); put("secret", clean.secret)
            put("prefix", clean.prefix); put("deviceLabel", clean.deviceLabel)
            put("senderRule", clean.senderRule); put("bodyRule", clean.bodyRule)
            put("redactCodes", clean.redactCodes)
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
            RelaySettings(
                monitoring = json.optBoolean("monitoring"), autoForward = json.optBoolean("autoForward", true),
                webhook = json.optString("webhook"), secret = json.optString("secret"),
                prefix = json.optString("prefix", "短信桥"), deviceLabel = json.optString("deviceLabel", "我的安卓设备"),
                senderRule = json.optString("senderRule"), bodyRule = json.optString("bodyRule"),
                redactCodes = json.optBoolean("redactCodes", true),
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

    companion object { private const val ALIAS = "sms_bridge_settings_v1" }
}
