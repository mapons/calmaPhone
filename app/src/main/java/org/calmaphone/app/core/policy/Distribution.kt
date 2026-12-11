package org.calmaphone.app.core.policy

import org.calmaphone.app.BuildConfig

/**
 * What the current distribution (product flavor) of the app ships.
 *
 * The values themselves live in `BuildConfig`, set per flavor in `app/build.gradle.kts`; this
 * object is the one place that turns them into product decisions, so a screen never has to know
 * which flag backs which feature.
 *
 *  - `play`: distributed through Google Play. Self-update is Play's job and its policy forbids an
 *    in-app installer; SMS permissions are restricted to default SMS handlers, which this app is
 *    not, so the SMS app is left out; the activation-code route to Premium is offered only when
 *    Google Play Billing cannot run on the phone; device admin is never requested as uninstall
 *    protection.
 *  - `deviceOwner`: provisioned kiosks installed by ADB or QR. Keeps everything.
 */
object Distribution {

    const val NAME: String = BuildConfig.DISTRIBUTION

    /** The in-app OTA installer exists in this build. */
    const val SELF_UPDATE_SUPPORTED: Boolean = BuildConfig.SELF_UPDATE_SUPPORTED

    /** The Calma SMS app and its permissions exist in this build. */
    const val SMS_FEATURE_SUPPORTED: Boolean = BuildConfig.SMS_FEATURE_SUPPORTED

    /**
     * Whether this build declares and reads Android's system CallLog provider (`READ_CALL_LOG`).
     * Disabled on Google Play (policy forbids Call Log permissions in launchers); the Play build
     * keeps an on-device call history fed directly by InCallService and CallHelper instead.
     */
    const val SYSTEM_CALL_LOG_SUPPORTED: Boolean = BuildConfig.SYSTEM_CALL_LOG_SUPPORTED

    /**
     * Whether the Premium screen always offers the activation-code entry. When false it appears
     * only once Google Play reports that billing is not possible on this phone (no Play Store or
     * no Google account), which is the one case Play's payment policy leaves to the developer.
     */
    const val ACTIVATION_CODE_ALWAYS_OFFERED: Boolean = BuildConfig.ACTIVATION_CODE_ALWAYS_OFFERED

    /**
     * Whether a phone that is not Device Owner is asked to activate device admin. On such a phone
     * the admin does nothing but make uninstalling a two-step job (screen pinning does not need
     * it), and Google Play removes apps that make themselves harder to remove
     * (docs/google-play-release.md), so the `play` build neither requires it in setup nor shows
     * the "uninstall protection is off" card. T-214 (P-02, P-06).
     */
    const val UNINSTALL_PROTECTION_OFFERED: Boolean = BuildConfig.UNINSTALL_PROTECTION_OFFERED

    /**
     * Premium is switched on in this build. When false: no trial clock, no Play Billing
     * connection, and no premium UI (card, wizard notice, trial warnings, padlock badges).
     * Features keep their `tier` in `features_config.json` but are never locked.
     */
    const val PREMIUM_ENABLED: Boolean = BuildConfig.PREMIUM_ENABLED

    /**
     * Text-to-speech is switched on in this build. When false: the TextToSpeech engine is never
     * created and no read-aloud setting rows or buttons are shown. The `tts_auto_read` DataStore
     * key stays (production contract).
     */
    const val TTS_ENABLED: Boolean = BuildConfig.TTS_ENABLED

    /** Feature ids to drop from the catalog because this distribution cannot back them. */
    val unsupportedFeatureIds: Set<String> = buildSet {
        if (!SMS_FEATURE_SUPPORTED) add(FEATURE_CUSTOM_SMS)
    }

    /** Permission ids to drop from the catalog because this distribution does not declare them. */
    val unsupportedPermissionIds: Set<String> = buildSet {
        if (!SYSTEM_CALL_LOG_SUPPORTED) add(PERM_READ_CALL_LOG)
    }

    const val FEATURE_CUSTOM_SMS = "feature_custom_sms"
    const val PERM_READ_CALL_LOG = "perm_read_call_log"
}
