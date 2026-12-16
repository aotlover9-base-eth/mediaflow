package com.mediaflow.app.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.mediaflow.app.core.common.AppError
import com.mediaflow.app.core.common.AppResult
import com.mediaflow.app.core.logging.LocalLog
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

data class EncryptedSecret(
    val cipherTextBase64: String,
    val ivBase64: String,
)

/**
 * Encrypts and decrypts network share passwords with AES-256-GCM backed by Android Keystore
 * under alias [KEY_ALIAS]. Plaintext passwords are never written to disk or logged.
 */
@Singleton
class SecretCipher @Inject constructor() {

    fun encrypt(plainText: String): AppResult<EncryptedSecret> =
        runCatching {
            val key = getOrCreateKeyStoreKey()
            encryptWithKey(plainText, key)
        }.fold(
            onSuccess = { AppResult.Success(it) },
            onFailure = { err ->
                LocalLog.w("SecretCipher", "Failed to encrypt secret", err)
                AppResult.Failure(AppError.Unknown("Could not encrypt credentials"))
            },
        )

    fun decrypt(cipherTextBase64: String, ivBase64: String): AppResult<String> =
        runCatching {
            val key = getExistingKeyStoreKey()
                ?: return AppResult.Failure(AppError.AccessDenied("Saved password can't be read. Enter it again."))
            decryptWithKey(cipherTextBase64, ivBase64, key)
        }.fold(
            onSuccess = { AppResult.Success(it) },
            onFailure = { err ->
                LocalLog.w("SecretCipher", "Failed to decrypt secret", err)
                AppResult.Failure(AppError.AccessDenied("Saved password can't be read. Enter it again."))
            },
        )

    internal fun encryptWithKey(plainText: String, secretKey: SecretKey): EncryptedSecret {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val cipherBytes = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
        val encoder = Base64.getEncoder()
        return EncryptedSecret(
            cipherTextBase64 = encoder.encodeToString(cipherBytes),
            ivBase64 = encoder.encodeToString(cipher.iv),
        )
    }

    internal fun decryptWithKey(
        cipherTextBase64: String,
        ivBase64: String,
        secretKey: SecretKey,
    ): String {
        val decoder = Base64.getDecoder()
        val cipherBytes = decoder.decode(cipherTextBase64)
        val iv = decoder.decode(ivBase64)
        require(iv.size == GCM_IV_LENGTH_BYTES) { "Invalid GCM IV length" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        val plainBytes = cipher.doFinal(cipherBytes)
        return String(plainBytes, StandardCharsets.UTF_8)
    }

    private fun getExistingKeyStoreKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    }

    private fun getOrCreateKeyStoreKey(): SecretKey {
        getExistingKeyStoreKey()?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        const val KEY_ALIAS = "mediaflow.shares.v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_LENGTH_BYTES = 12
        private const val GCM_TAG_LENGTH_BITS = 128
    }
}
