package com.mediaflow.app.core.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.inject.Inject
import javax.inject.Singleton

data class PinHashResult(
    val hashBase64: String,
    val saltBase64: String,
    val iterations: Int,
)

/**
 * Hashes and verifies 4-to-8 digit app lock PINs using PBKDF2WithHmacSHA256
 * (100,000 iterations, random 16-byte salt) and constant-time comparison.
 */
@Singleton
class PinHasher @Inject constructor() {

    private val random = SecureRandom()

    fun isValidPinFormat(pin: String): Boolean =
        pin.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH && pin.all { it in '0'..'9' }

    fun hashPin(
        pin: String,
        iterations: Int = DEFAULT_ITERATIONS,
    ): PinHashResult {
        require(isValidPinFormat(pin)) { "PIN must be $MIN_PIN_LENGTH to $MAX_PIN_LENGTH digits." }
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val digest = deriveKey(pin.toCharArray(), salt, iterations)
        val encoder = Base64.getEncoder()
        return PinHashResult(
            hashBase64 = encoder.encodeToString(digest),
            saltBase64 = encoder.encodeToString(salt),
            iterations = iterations,
        )
    }

    fun verifyPin(
        candidatePin: String,
        storedHashBase64: String,
        storedSaltBase64: String,
        iterations: Int,
    ): Boolean {
        if (!isValidPinFormat(candidatePin)) return false
        if (storedHashBase64.isBlank() || storedSaltBase64.isBlank() || iterations <= 0) return false
        return runCatching {
            val decoder = Base64.getDecoder()
            val salt = decoder.decode(storedSaltBase64)
            val expectedHash = decoder.decode(storedHashBase64)
            val candidateHash = deriveKey(candidatePin.toCharArray(), salt, iterations)
            // Constant-time byte array comparison prevents timing leaks.
            MessageDigest.isEqual(expectedHash, candidateHash)
        }.getOrDefault(false)
    }

    private fun deriveKey(chars: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(chars, salt, iterations, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    companion object {
        const val MIN_PIN_LENGTH = 4
        const val MAX_PIN_LENGTH = 8
        const val DEFAULT_ITERATIONS = 100_000
        private const val SALT_BYTES = 16
        private const val KEY_BITS = 256
        private const val ALGORITHM = "PBKDF2WithHmacSHA256"
    }
}
