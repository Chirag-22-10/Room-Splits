package com.roomsplits.app.data.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.api.AuthTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Tokens encrypted with AES-256-GCM under a non-exportable Android Keystore key, then kept in private prefs.
 * If the key is ever lost (e.g. data restored to a new device) decryption fails and the user simply logs in again.
 */
class KeystoreTokenStorage(context: Context) : TokenStorage {
    private val prefs = context.getSharedPreferences("roomsplits.auth", Context.MODE_PRIVATE)

    override suspend fun read(): AuthTokens? = withContext(Dispatchers.IO) {
        val stored = prefs.getString(KEY, null) ?: return@withContext null
        runCatching {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
            val json = cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES).decodeToString()
            AppJson.decodeFromString(AuthTokens.serializer(), json)
        }.onFailure { prefs.edit().remove(KEY).commit() }.getOrNull()
    }

    override suspend fun write(tokens: AuthTokens) = withContext(Dispatchers.IO) {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val ciphertext = cipher.doFinal(AppJson.encodeToString(AuthTokens.serializer(), tokens).encodeToByteArray())
        prefs.edit().putString(KEY, Base64.encodeToString(cipher.iv + ciphertext, Base64.NO_WRAP)).commit()
        Unit
    }

    override suspend fun clear() = withContext(Dispatchers.IO) {
        prefs.edit().remove(KEY).commit()
        Unit
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generateKey()
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "roomsplits.auth.tokens"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY = "tokens"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
