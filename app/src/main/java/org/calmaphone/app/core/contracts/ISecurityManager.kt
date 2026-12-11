package org.calmaphone.app.core.contracts

import kotlinx.coroutines.flow.Flow

/**
 * Contract for PIN authentication, Kiosk management, and critical security states.
 */
interface ISecurityManager {
    /** Checks a PIN without charging the rate limiter. Use for predicates and per-keystroke checks. */
    suspend fun checkPin(inputPin: String): Boolean

    /** Whether the PIN is still the factory default, without charging an attempt. */
    suspend fun isPinDefaultValue(): Boolean

    /** Charges a real submission's outcome to the rate limiter. */
    suspend fun recordAttempt(success: Boolean)

    /** Checks a PIN AND charges the attempt. Only for a genuine submission. */
    suspend fun verifyPin(inputPin: String): Boolean
    suspend fun setPin(newPin: String)
    fun verifyMasterPin(inputPin: String): Boolean
    fun isLockedOut(): Boolean = false
    fun getLockoutRemainingSeconds(): Int = 0

    /**
     * SEC-03: charges a failed attempt for a guess that was abandoned by leaving the screen,
     * fire-and-forget, on a scope that outlives the caller.
     *
     * The PIN screen can leave composition through more than its own Back/timeout handlers -- a
     * Home-button request pops the back stack directly, disposing the screen without calling back
     * into it at all. A charge started on the screen's own `rememberCoroutineScope()` races its own
     * cancellation when the screen disposes; this is for firing it from `DisposableEffect.onDispose`
     * instead, on a scope that belongs to the manager rather than the screen. A no-op while already
     * locked out, so leaving a locked-out screen cannot extend the lockout.
     */
    fun recordAbandonedAttempt() {}

    val isKioskEnabled: Flow<Boolean>
    suspend fun setKioskEnabled(enabled: Boolean)

    /** Screen pinning in non-Device Owner mode. Disabled by default. */
    val isPinningEnabled: Flow<Boolean>
    suspend fun setPinningEnabled(enabled: Boolean)

    val isLockscreenEnabled: Flow<Boolean>
    suspend fun setLockscreenEnabled(enabled: Boolean)

    val isOnboardingCompleted: Flow<Boolean>
    suspend fun setOnboardingCompleted(completed: Boolean)

    val isFirstConfigCompleted: Flow<Boolean>
    suspend fun setFirstConfigCompleted(value: Boolean)

    val isQrProvisioned: Flow<Boolean>
    suspend fun setQrProvisioned(value: Boolean)
}
