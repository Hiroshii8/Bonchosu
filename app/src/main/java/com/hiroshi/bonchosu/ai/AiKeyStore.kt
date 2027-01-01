package com.hiroshi.bonchosu.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.hiroshi.bonchosu.AiKeys
import com.hiroshi.bonchosu.data.settings.AiProvider
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Your AI API keys (one per provider), encrypted with a key that never leaves the Android Keystore.
 * Kept in its own preferences file, not in the settings DataStore, so they are never written into a backup file
 * (and app backups are off anyway). Never logged.
 */
class AiKeyStore(context: Context) : AiKeys {
    private val prefs = context.applicationContext.getSharedPreferences("ai_secure", Context.MODE_PRIVATE)

    override fun hasKey(p: AiProvider): Boolean = prefs.contains(pref(p))

    override fun get(p: AiProvider): String? {
        val stored = prefs.getString(pref(p), null) ?: return null
        return runCatching {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val iv = bytes.copyOfRange(0, IV_BYTES)
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES), Charsets.UTF_8)
        }.getOrNull() // a key the Keystore can no longer open (e.g. after a restore) reads as "no key"
    }

    override fun set(p: AiProvider, apiKey: String) {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val sealed = cipher.iv + cipher.doFinal(apiKey.trim().toByteArray(Charsets.UTF_8))
        prefs.edit().putString(pref(p), Base64.encodeToString(sealed, Base64.NO_WRAP)).apply()
    }

    override fun clear(p: AiProvider) = prefs.edit().remove(pref(p)).apply()

    // The Claude key keeps its original name, so a key saved before Gemini existed still works.
    private fun pref(p: AiProvider) = when (p) {
        AiProvider.CLAUDE -> "api_key"
        AiProvider.GEMINI -> "gemini_api_key"
    }

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private companion object {
        const val ALIAS = "bonchosu-ai-key"
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
    }
}
