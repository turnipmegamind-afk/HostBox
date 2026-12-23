package id.pondok.server.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.dataStore by preferencesDataStore("settings")

data class AppSettings(val onboarded: Boolean = false, val startOnBoot: Boolean = false)
data class RuntimeConfig(val rootMode: Boolean = false, val lanAccess: Boolean = false)

class SettingsStore(private val context: Context) {
    private val onboarded = booleanPreferencesKey("onboarded")
    private val boot = booleanPreferencesKey("start_on_boot")
    private val root = booleanPreferencesKey("root_mode")
    private val lan = booleanPreferencesKey("lan_access")

    val app = context.dataStore.data.map { AppSettings(it[onboarded] ?: false, it[boot] ?: false) }
    val runtime = context.dataStore.data.map { RuntimeConfig(it[root] ?: false, it[lan] ?: false) }

    suspend fun runtimeNow() = runtime.first()
    suspend fun setApp(value: AppSettings) { context.dataStore.edit { it[onboarded] = value.onboarded; it[boot] = value.startOnBoot } }
    suspend fun setRuntime(value: RuntimeConfig) { context.dataStore.edit { it[root] = value.rootMode; it[lan] = value.lanAccess } }
}

/** AES-GCM with a non-exportable Android Keystore key; only ciphertext is stored. */
class SecretStore(context: Context) {
    private val prefs = context.getSharedPreferences("secrets", Context.MODE_PRIVATE)
    private val alias = "pondok-secrets"
    // Keystore decryption is slow; keep decrypted values for the lifetime of the process.
    private val cache = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun put(name: String, value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val data = cipher.iv + cipher.doFinal(value.toByteArray())
        prefs.edit().putString(name, Base64.encodeToString(data, Base64.NO_WRAP)).apply()
        cache[name] = value
    }

    fun get(name: String): String? {
        cache[name]?.let { return it }
        val stored = prefs.getString(name, null) ?: return null
        return runCatching {
            val data = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12))
            String(cipher.doFinal(data, 12, data.size - 12))
        }.getOrNull()?.also { cache[name] = it }
    }

    fun remove(name: String) {
        prefs.edit().remove(name).apply()
        cache.remove(name)
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
}
