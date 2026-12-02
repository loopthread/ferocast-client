package io.github.loopthread.ferocastclient.data.storage

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

actual class TokenStorage : TokenStore {
    actual override fun getToken(): String? {
        val ctx = AppContextHolder.context ?: return null
        migrateLegacyToken(ctx)
        val encoded = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null) ?: return null
        return runCatching { decrypt(encoded) }.getOrElse {
            // A invalidated Keystore cannot be recovered; require a fresh sign-in.
            ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().remove(KEY).commit()
            null
        }
    }

    actual override fun setToken(token: String?) {
        val ctx = AppContextHolder.context ?: return
        val editor = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
        if (token.isNullOrBlank()) {
            editor.remove(KEY)
        } else {
            editor.putString(KEY, encrypt(token))
        }
        editor.commit()
    }

    private fun encrypt(token: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv + encrypted, Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun decrypt(encoded: String): String {
        val bytes = Base64.decode(encoded, Base64.NO_WRAP or Base64.NO_PADDING)
        require(bytes.size > IV_SIZE) { "Invalid encrypted token" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, bytes.copyOfRange(0, IV_SIZE)))
        return cipher.doFinal(bytes.copyOfRange(IV_SIZE, bytes.size)).toString(Charsets.UTF_8)
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        val spec = KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    /** Reads the previous security-crypto file once, then removes the legacy preferences. */
    private fun migrateLegacyToken(ctx: Context) {
        if (ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).contains(KEY)) return
        val legacy = runCatching {
            val masterKey = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)
            EncryptedSharedPreferences.create(
                LEGACY_FILE,
                masterKey,
                ctx,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }.getOrNull() ?: return
        val token = runCatching { legacy.getString(KEY, null) }.getOrNull()
        if (!token.isNullOrBlank()) setToken(token)
        runCatching { legacy.edit().clear().commit() }
    }

    private companion object {
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val KEY_ALIAS = "ferocast_bearer_token"
        const val FILE = "ferocast_secure_token"
        const val LEGACY_FILE = "ferocast_secure_prefs"
        const val KEY = "token"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
        const val TAG_BITS = 128
    }
}
