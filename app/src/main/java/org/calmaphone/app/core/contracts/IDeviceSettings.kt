package org.calmaphone.app.core.contracts

import org.calmaphone.app.core.telephony.CallFilterMode
import kotlinx.coroutines.flow.Flow

/**
 * Contract for device-level preferences: display, volumes, telephony filters, layout.
 */
interface IDeviceSettings {
    /** Synchronous snapshot of Home screen settings (see [HomeSettingsNow]). */
    fun homeSettingsNow(): HomeSettingsNow

    val isWhitelistEnabled: Flow<Boolean>
    suspend fun setWhitelistEnabled(enabled: Boolean)

    val isExternalAppsEnabled: Flow<Boolean>
    suspend fun setExternalAppsEnabled(enabled: Boolean)

    val homeColumns: Flow<Int>
    suspend fun setHomeColumns(columns: Int)

    val visibleApps: Flow<Set<String>>
    suspend fun setVisibleApps(packages: Set<String>)

    val favoriteApps: Flow<List<String>>
    suspend fun setFavoriteApps(packages: List<String>)

    val is24HourFormat: Flow<Boolean>
    suspend fun set24HourFormat(is24Hour: Boolean)

    val isDarkTheme: Flow<Boolean>
    suspend fun setDarkTheme(enabled: Boolean)

    val isAutoBrightness: Flow<Boolean>
    suspend fun setAutoBrightness(enabled: Boolean)

    val screenBrightnessLevel: Flow<Float>
    suspend fun setScreenBrightnessLevel(level: Float)

    /**
     * Synchronous snapshot of the three configured stream levels, for enforcement that runs
     * before any flow has emitted (process start). Null means "not configured".
     */
    fun ringVolumeLevelNow(): Int? = null
    fun voiceVolumeLevelNow(): Int? = null
    fun notifVolumeLevelNow(): Int? = null

    val ringVolumeLevel: Flow<Int?>
    val voiceVolumeLevel: Flow<Int?>
    val notifVolumeLevel: Flow<Int?>
    suspend fun setRingVolumeLevel(level: Int)
    suspend fun setVoiceVolumeLevel(level: Int)
    suspend fun setNotifVolumeLevel(level: Int)

    val ringtoneUri: Flow<String?>
    suspend fun setRingtoneUri(uri: String?)

    val notificationToneUri: Flow<String?>
    suspend fun setNotificationToneUri(uri: String?)

    val vibrateOnNotifications: Flow<Boolean>
    suspend fun setVibrateOnNotifications(enabled: Boolean)

    val autoHandsfreeEnabled: Flow<Boolean>
    suspend fun setAutoHandsfreeEnabled(enabled: Boolean)

    val userCanToggleHandsfree: Flow<Boolean>
    suspend fun setUserCanToggleHandsfree(enabled: Boolean)

    val isTtsAutoReadEnabled: Flow<Boolean>
    suspend fun setTtsAutoReadEnabled(enabled: Boolean)

    val isButtonClickSoundEnabled: Flow<Boolean>
    suspend fun setButtonClickSoundEnabled(enabled: Boolean)
    fun isButtonClickSoundEnabledNow(): Boolean = true

    val isTemporarySilenceButtonEnabled: Flow<Boolean>
    suspend fun setTemporarySilenceButtonEnabled(enabled: Boolean)

    val callFilterMode: Flow<CallFilterMode>

    /**
     * The filter mode read synchronously from the in-memory snapshot.
     *
     * N-07: the three call paths that need it are system callbacks on the main thread -- Telecom's
     * onCallAdded, the PHONE_STATE broadcast, and onScreenCall -- and each was doing
     * `runBlocking { callFilterMode.first() }`, i.e. blocking the UI thread on disk I/O while a
     * call was arriving.
     */
    fun callFilterModeNow(): CallFilterMode

    /** Automatic hands-free, read synchronously. Same reason as [callFilterModeNow]. */
    fun autoHandsfreeEnabledNow(): Boolean
    suspend fun setCallFilterMode(mode: CallFilterMode)

    val callFilterBypassUntil: Flow<Long>
    fun callFilterBypassUntilNow(): Long
    suspend fun setCallFilterBypassUntil(epochMs: Long)

    val antiScamWarningEnabled: Flow<Boolean>
    fun antiScamWarningEnabledNow(): Boolean
    suspend fun setAntiScamWarningEnabled(enabled: Boolean)

    val secretFamilyWord: Flow<String>
    fun secretFamilyWordNow(): String
    suspend fun setSecretFamilyWord(word: String)

    val sensitiveAppsCallGuard: Flow<Set<String>>
    fun sensitiveAppsCallGuardNow(): Set<String>
    suspend fun setSensitiveAppsCallGuard(packages: Set<String>)

    val smsAntiSmishingEnabled: Flow<Boolean>
    fun smsAntiSmishingEnabledNow(): Boolean
    suspend fun setSmsAntiSmishingEnabled(enabled: Boolean)

    val autoAnswerEnabled: Flow<Boolean>
    fun autoAnswerEnabledNow(): Boolean
    suspend fun setAutoAnswerEnabled(enabled: Boolean)

    val autoAnswerNumbers: Flow<Set<String>>
    fun autoAnswerNumbersNow(): Set<String>
    suspend fun setAutoAnswerNumbers(numbers: Set<String>)

    val callHistoryViewedAt: Flow<Long>
    suspend fun setCallHistoryViewedAt(timestamp: Long)
    fun callHistoryViewedAtNow(): Long

    val messagesViewedAt: Flow<Long>

    /**
     * The read marker, read synchronously from the in-memory snapshot.
     *
     * The Messages screen stamps a new marker as soon as it opens, so it needs the previous value
     * on the very first composition to decide which messages to present as new (N-05). Collecting
     * the flow would race its own write.
     */
    fun messagesViewedAtNow(): Long

    /**
     * X-12: swaps the remembered set of granted permissions for [current], returning the previous
     * one. Persisted, because a revocation kills the process and an in-memory record dies with it.
     */
    fun exchangeSeenGrantedPermissions(current: Set<String>): Set<String>
    suspend fun setMessagesViewedAt(timestamp: Long)

    val launchCount: Flow<Int>
    suspend fun incrementLaunchCount(): Int

    val updatesUrl: Flow<String>
    suspend fun setUpdatesUrl(url: String)

    val isAutoCheckUpdatesEnabled: Flow<Boolean>
    suspend fun setAutoCheckUpdatesEnabled(enabled: Boolean)

    val appliedPoliciesVersion: Flow<Int>
    suspend fun setAppliedPoliciesVersion(version: Int)
}
