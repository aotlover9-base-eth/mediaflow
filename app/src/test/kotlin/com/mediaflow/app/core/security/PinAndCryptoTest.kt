package com.mediaflow.app.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import javax.crypto.KeyGenerator

class PinAndCryptoTest {

    private val hasher = PinHasher()
    private val cipher = SecretCipher()

    @Test
    fun pinHasher_validatesLengthAndDigits() {
        assertFalse(hasher.isValidPinFormat("123"))
        assertFalse(hasher.isValidPinFormat("123456789"))
        assertFalse(hasher.isValidPinFormat("12a4"))
        assertTrue(hasher.isValidPinFormat("1234"))
        assertTrue(hasher.isValidPinFormat("12345678"))
    }

    @Test
    fun pinHasher_hashesAndVerifiesWithRandomSalt() {
        val result1 = hasher.hashPin("4829")
        val result2 = hasher.hashPin("4829")

        assertEquals(PinHasher.DEFAULT_ITERATIONS, result1.iterations)
        assertNotEquals(result1.saltBase64, result2.saltBase64)
        assertNotEquals(result1.hashBase64, result2.hashBase64)

        assertTrue(hasher.verifyPin("4829", result1.hashBase64, result1.saltBase64, result1.iterations))
        assertFalse(hasher.verifyPin("4820", result1.hashBase64, result1.saltBase64, result1.iterations))
        assertFalse(hasher.verifyPin("4829", result1.hashBase64, result2.saltBase64, result1.iterations))
    }

    @Test
    fun secretCipher_roundTripsWithRandom12ByteIvAndRejectsTampering() {
        val keyGen = KeyGenerator.getInstance("AES").apply { init(256) }
        val key = keyGen.generateKey()

        val enc1 = cipher.encryptWithKey("s3cr3t-smb-pass", key)
        val enc2 = cipher.encryptWithKey("s3cr3t-smb-pass", key)

        assertNotEquals(enc1.ivBase64, enc2.ivBase64)
        assertEquals(12, Base64.getDecoder().decode(enc1.ivBase64).size)
        assertEquals("s3cr3t-smb-pass", cipher.decryptWithKey(enc1.cipherTextBase64, enc1.ivBase64, key))

        val tampered = enc1.cipherTextBase64.dropLast(2) + "AA"
        val failed = runCatching { cipher.decryptWithKey(tampered, enc1.ivBase64, key) }.isFailure
        assertTrue(failed)
    }

    @Test
    fun lockPolicy_triggers30sLockoutEveryFiveStrikes() {
        val now = 1_000_000L
        var count = 0
        for (attempt in 1..4) {
            val outcome = LockPolicy.recordFailure(count, now)
            count = outcome.newFailedCount
            assertFalse(outcome.didTriggerLockout)
            assertEquals(5 - attempt, outcome.triesRemainingBeforeLockout)
        }

        val fifth = LockPolicy.recordFailure(count, now)
        assertTrue(fifth.didTriggerLockout)
        assertEquals(5, fifth.newFailedCount)
        assertEquals(now + 30_000L, fifth.lockoutUntilMs)
        assertTrue(LockPolicy.isLockedOut(fifth.lockoutUntilMs, now + 10_000L))
        assertEquals(20, LockPolicy.remainingLockoutSeconds(fifth.lockoutUntilMs, now + 10_000L))
        assertFalse(LockPolicy.isLockedOut(fifth.lockoutUntilMs, now + 30_000L))

        val tenth = LockPolicy.recordFailure(9, now + 40_000L)
        assertTrue(tenth.didTriggerLockout)
        assertEquals(10, tenth.newFailedCount)
    }

    @Test
    fun lockPolicy_evaluatesLaunchAndLockAfterThresholds() {
        assertTrue(LockPolicy.shouldLockOnLaunch(appLockEnabled = true, pinConfigured = true))
        assertFalse(LockPolicy.shouldLockOnLaunch(appLockEnabled = true, pinConfigured = false))

        assertTrue(
            LockPolicy.shouldLockOnResume(
                appLockEnabled = true,
                pinConfigured = true,
                lockAfterSeconds = 0,
                lastBackgroundedMs = 5_000L,
                nowMs = 5_100L,
            ),
        )
        assertFalse(
            LockPolicy.shouldLockOnResume(
                appLockEnabled = true,
                pinConfigured = true,
                lockAfterSeconds = 60,
                lastBackgroundedMs = 10_000L,
                nowMs = 69_999L,
            ),
        )
        assertTrue(
            LockPolicy.shouldLockOnResume(
                appLockEnabled = true,
                pinConfigured = true,
                lockAfterSeconds = 60,
                lastBackgroundedMs = 10_000L,
                nowMs = 70_000L,
            ),
        )
    }
}
