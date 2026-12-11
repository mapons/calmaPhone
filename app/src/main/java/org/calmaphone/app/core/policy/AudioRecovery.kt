package org.calmaphone.app.core.policy

/**
 * Evaluates whether the phone is muted, and whether the app can automatically recover sound.
 *
 * The product requirement is "zero communication drop": senior users must not miss calls due to accidental silencing.
 * Restoring sound mode (`RINGER_MODE_NORMAL` and `setInterruptionFilter`) requires Do Not Disturb access
 * (`ACCESS_NOTIFICATION_POLICY`).
 */
enum class SoundState {
    /** Sounds normally: neither silent/vibration nor DND filtering. */
    NORMAL,

    /** Temporarily silenced on purpose with an active timer. Will restore automatically. */
    TEMPORARY_SILENCE,

    /** Silenced accidentally, but the app has sufficient permissions to restore volume. */
    RECOVERABLE_SILENCE,

    /** Silenced and the app CANNOT unmute it: manual user grant of DND permission is required. */
    UNRECOVERABLE_SILENCE
}

/** Warning banner displayed to the caregiver in Admin Settings. */
enum class SilenceWarning {
    /** Currently muted and cannot be unmuted automatically. Urgent. */
    MUTED_NO_RECOVERY,

    /** Sounding normally, but missing DND access needed in case it is muted later. Preventive. */
    MUTE_RISK
}

object AudioRecovery {

    /**
     * @param ringerNormal sound mode is `RINGER_MODE_NORMAL`.
     * @param noDndFilter Do Not Disturb allows all interruptions (`INTERRUPTION_FILTER_ALL`).
     * @param dndGranted app has Do Not Disturb access (`isNotificationPolicyAccessGranted`).
     * @param temporarySilence a temporary silence timer is active.
     * @param lastRecoveryFailed the most recent attempt to restore volume threw an exception or failed.
     */
    fun evaluate(
        ringerNormal: Boolean,
        noDndFilter: Boolean,
        dndGranted: Boolean,
        temporarySilence: Boolean,
        lastRecoveryFailed: Boolean
    ): SoundState {
        if (temporarySilence) return SoundState.TEMPORARY_SILENCE
        if (ringerNormal && noDndFilter) return SoundState.NORMAL

        if (!noDndFilter && !dndGranted) return SoundState.UNRECOVERABLE_SILENCE
        if (lastRecoveryFailed) return SoundState.UNRECOVERABLE_SILENCE

        return SoundState.RECOVERABLE_SILENCE
    }

    /**
     * Warning message for caregiver, or null if normal.
     */
    fun warningForCaregiver(
        state: SoundState,
        dndGranted: Boolean,
        isDeviceOwner: Boolean
    ): SilenceWarning? = when {
        state == SoundState.UNRECOVERABLE_SILENCE -> SilenceWarning.MUTED_NO_RECOVERY
        !dndGranted && isDeviceOwner -> SilenceWarning.MUTE_RISK
        else -> null
    }
}
