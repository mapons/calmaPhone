package org.calmaphone.app.core.policy

/**
 * Rules for when and how the senior lock screen (the Calma 3D padlock) is active.
 *
 * T-308 (owner decision 2026-10-18):
 * - Standard mode: there is no padlock. Android's own lock screen (PIN, pattern, fingerprint) is
 *   the phone's lock, and the padlock can neither be chosen nor shown, whatever the stored setting.
 * - Device Owner: the caregiver chooses the lock type, "Candado Calma" (the setting on, the
 *   default) or "Bloqueo de Android" (off). There is no "no lock" option: the padlock disables
 *   Android's keyguard (`setKeyguardDisabled(true)`) and turning it off re-enables it, see
 *   `KeyguardPolicySync`.
 *
 * Android refuses `setKeyguardDisabled(true)` while the phone has a secure lock, so a Device Owner
 * phone with the padlock on AND a PIN, pattern or fingerprint shows both locks one after the other
 * ([LockState.hasTwoLocks]).
 */
enum class LockReason {
    /** Device Owner: the caregiver chooses between the Calma padlock and Android's own lock. */
    AVAILABLE,

    /** Standard mode: Android's own lock screen is the phone's only lock. */
    MANAGED_BY_ANDROID
}

data class LockState(
    val reason: LockReason,
    /** Whether the administrator can choose the lock type. */
    val canBeChosen: Boolean,
    /** Whether the custom lock screen should be displayed. */
    val isActive: Boolean,
    /**
     * Device Owner with the padlock on while Android also has a secure lock: Android keeps its
     * keyguard, so the senior meets the padlock and then Android's own lock.
     */
    val hasTwoLocks: Boolean = false
)

object LockScreenPolicy {

    /** The padlock's entry in `assets/features_config.json`. */
    const val FEATURE_ID = "feature_lock_screen"

    /**
     * Whether the padlock exists on this phone at all: offered as a choice, listed among the
     * features and asked permissions for. Device Owner only.
     */
    fun isAvailable(isDeviceOwner: Boolean): Boolean = isDeviceOwner

    /**
     * @param isDeviceOwner true if app has Device Owner privileges.
     * @param hasAndroidLock true if Android has PIN, pattern, password, or biometrics enabled.
     * @param preference caregiver preference in Settings (`LOCKSCREEN_ENABLED`): padlock or Android lock.
     */
    fun evaluate(
        isDeviceOwner: Boolean,
        hasAndroidLock: Boolean,
        preference: Boolean
    ): LockState {
        if (!isAvailable(isDeviceOwner)) {
            return LockState(LockReason.MANAGED_BY_ANDROID, canBeChosen = false, isActive = false)
        }
        return LockState(
            LockReason.AVAILABLE,
            canBeChosen = true,
            isActive = preference,
            hasTwoLocks = preference && hasAndroidLock
        )
    }
}
