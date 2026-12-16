package com.mediaflow.app.core.security

/**
 * Pure policy rules for 5-strike 30-second lockouts and background lock-after timeouts (prompt.md §17).
 */
object LockPolicy {

    const val STRIKES_PER_LOCKOUT = 5
    const val LOCKOUT_DURATION_MS = 30_000L

    val VALID_LOCK_AFTER_OPTIONS_SECONDS = listOf(0, 60, 300, 900)

    data class FailureOutcome(
        val newFailedCount: Int,
        val lockoutUntilMs: Long,
        val didTriggerLockout: Boolean,
        val triesRemainingBeforeLockout: Int,
    )

    fun recordFailure(
        currentFailedCount: Int,
        nowMs: Long,
    ): FailureOutcome {
        val nextCount = (currentFailedCount.coerceAtLeast(0)) + 1
        val remainder = nextCount % STRIKES_PER_LOCKOUT
        val triggered = remainder == 0
        val lockoutUntil = if (triggered) nowMs + LOCKOUT_DURATION_MS else 0L
        val triesLeft = if (triggered) 0 else STRIKES_PER_LOCKOUT - remainder
        return FailureOutcome(
            newFailedCount = nextCount,
            lockoutUntilMs = lockoutUntil,
            didTriggerLockout = triggered,
            triesRemainingBeforeLockout = triesLeft,
        )
    }

    fun isLockedOut(lockoutUntilMs: Long, nowMs: Long): Boolean =
        lockoutUntilMs > nowMs

    fun remainingLockoutSeconds(lockoutUntilMs: Long, nowMs: Long): Int {
        val diff = lockoutUntilMs - nowMs
        if (diff <= 0L) return 0
        return ((diff + 999L) / 1000L).toInt()
    }

    fun shouldLockOnLaunch(
        appLockEnabled: Boolean,
        pinConfigured: Boolean,
    ): Boolean = appLockEnabled && pinConfigured

    fun shouldLockOnResume(
        appLockEnabled: Boolean,
        pinConfigured: Boolean,
        lockAfterSeconds: Int,
        lastBackgroundedMs: Long,
        nowMs: Long,
    ): Boolean {
        if (!appLockEnabled || !pinConfigured) return false
        if (lastBackgroundedMs <= 0L) return false
        if (lockAfterSeconds <= 0) return true
        val elapsedMs = (nowMs - lastBackgroundedMs).coerceAtLeast(0L)
        return elapsedMs >= lockAfterSeconds * 1000L
    }
}
