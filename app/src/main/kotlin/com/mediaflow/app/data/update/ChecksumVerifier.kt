package com.mediaflow.app.data.update

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Computes and verifies lowercase hexadecimal SHA-256 digests for downloaded update APKs.
 */
@Singleton
class ChecksumVerifier @Inject constructor() {

    fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toLowerHex()
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.toLowerHex()
    }

    fun verify(file: File, expectedSha256: String): Boolean {
        if (!file.exists() || !file.isFile) return false
        val normalizedExpected = expectedSha256.trim().lowercase()
        if (normalizedExpected.length != 64) return false
        val actual = sha256Hex(file)
        return MessageDigest.isEqual(
            actual.toByteArray(Charsets.US_ASCII),
            normalizedExpected.toByteArray(Charsets.US_ASCII),
        )
    }

    private fun ByteArray.toLowerHex(): String =
        joinToString("") { "%02x".format(it) }
}
