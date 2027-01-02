package app.snapmind.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Services offered with one tap. Each needs the user's own key from [keyPage]. */
enum class AiProvider(val label: String, val url: String, val model: String, val keyPage: String) {
    GROQ("Groq (free)", AiConfig.DEFAULT_URL, AiConfig.DEFAULT_MODEL, "https://console.groq.com/keys"),
    OPENROUTER("OpenRouter (free)", "https://openrouter.ai/api/v1/", "openrouter/free", "https://openrouter.ai/keys"),
    GEMINI("Gemini", "https://generativelanguage.googleapis.com/v1beta/openai/", "gemini-flash-latest", "https://aistudio.google.com/apikey"),
}

data class AiConfig(
    val enabled: Boolean = false,
    val baseUrl: String = DEFAULT_URL,
    val model: String = DEFAULT_MODEL,
    val hasKey: Boolean = false,
    val lastError: String = "",
) {
    val host: String get() = runCatching { java.net.URL(baseUrl).host }.getOrDefault(baseUrl)

    companion object {
        /** Groq has a free tier with an OpenAI-compatible endpoint. Any service with the same request format works. */
        const val DEFAULT_URL = "https://api.groq.com/openai/v1/"
        const val DEFAULT_MODEL = "openai/gpt-oss-20b"
    }
}

/**
 * Settings of the optional AI reader. Kept in their own file, outside the database, so they are never
 * part of a SnapMind backup. The API key is encrypted with a key that never leaves the Android Keystore.
 */
class AiStore(context: Context) {
    private val store = context.getSharedPreferences("ai", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(read())
    val config: StateFlow<AiConfig> get() = state
    val current: AiConfig get() = state.value

    private fun read() = AiConfig(
        enabled = store.getBoolean("enabled", false),
        baseUrl = store.getString("url", null) ?: AiConfig.DEFAULT_URL,
        model = store.getString("model", null) ?: AiConfig.DEFAULT_MODEL,
        hasKey = store.contains("key"),
        lastError = store.getString("error", "").orEmpty(),
    )

    private fun publish() { state.value = read() }

    /** Saves the service details. A blank [key] keeps the stored one. Changing the service turns reading off. */
    @Synchronized
    fun save(baseUrl: String, model: String, key: String) {
        val url = baseUrl.trim().ifEmpty { AiConfig.DEFAULT_URL }.trimEnd('/') + "/"
        require(url.startsWith("https://")) { "The address must start with https://" }
        val moved = url != current.baseUrl
        val edit = store.edit().putString("url", url).putString("model", model.trim().ifEmpty { AiConfig.DEFAULT_MODEL }).remove("error")
        // A key belongs to one service; never send it to a different one.
        if (moved) edit.putBoolean("enabled", false).remove("key")
        if (key.isNotBlank()) edit.putString("key", encrypt(key.trim()))
        edit.apply()
        publish()
    }

    fun setEnabled(on: Boolean) { store.edit().putBoolean("enabled", on).remove("error").apply(); publish() }
    fun removeKey() { store.edit().remove("key").putBoolean("enabled", false).apply(); publish() }
    fun setError(message: String) { store.edit().putString("error", message).apply(); publish() }

    fun apiKey(): String? {
        val saved = store.getString("key", null) ?: return null
        return try {
            val bytes = Base64.decode(saved, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, bytes, 0, IV))
            String(cipher.doFinal(bytes, IV, bytes.size - IV), Charsets.UTF_8)
        } catch (e: GeneralSecurityException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    fun done(): Set<String> = store.getStringSet("done", emptySet()).orEmpty()
    @Synchronized fun markDone(id: Long) { store.edit().putStringSet("done", done() + id.toString()).apply() }
    fun forgetDone() { store.edit().remove("done").apply() }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, secret())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    private fun secret(): SecretKey {
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keys.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    private companion object {
        const val ALIAS = "snapmind-ai-key"
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV = 12
    }
}
