package org.calmaphone.app.core.admin

import android.content.Context
import android.os.SystemClock
import org.calmaphone.app.core.contracts.HomeSettingsNow
import org.calmaphone.app.core.contracts.IPinSecurityManager
import org.calmaphone.app.core.policy.PinLockoutPolicy
import org.calmaphone.app.core.settings.SettingsCatalog as S
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.telephony.CallFilterMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Typed facade for application configuration and administrator PIN security.
 *
 * Reads and writes are delegated to [SettingsStore] and governed by [S].
 */
class PinSecurityManager(
    private val store: SettingsStore,
    /**
     * M-04: one scope for the whole manager, instead of `CoroutineScope(Dispatchers.IO)` created
     * fresh at each call site that needed to write without suspending.
     *
     * Each of those was an unstructured scope with no parent and no way to cancel it: work started
     * from a screen that has since gone, owned by nobody, uncancellable and invisible to any test
     * that wants to wait for it. Here it belongs to the manager, which lives as long as the
     * process does -- which is the actual lifetime this work has.
     */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    /**
     * SEC-06: `elapsedRealtime()` behind a seam so the lockout's reboot- and clock-edit immunity
     * (see [PinLockoutPolicy]) can be exercised with a fake, test-controlled clock instead of the
     * real platform one. Defaults to the platform clock everywhere the app actually runs.
     */
    private val elapsedRealtimeMs: () -> Long = { SystemClock.elapsedRealtime() },
    /** Same seam for the wall clock, used only for the backward-compatible [S.PIN_LOCKOUT_UNTIL]. */
    private val wallClockMs: () -> Long = { System.currentTimeMillis() }
) : IPinSecurityManager {

    constructor(context: Context) : this(
        (context.applicationContext as? org.calmaphone.app.core.di.AppContainerProvider)?.container?.settingsStore ?: SettingsStore(context),
        (context.applicationContext as? org.calmaphone.app.core.di.AppContainerProvider)?.container?.appScope ?: CoroutineScope(SupervisorJob() + Dispatchers.IO)
    )

    override fun homeSettingsNow(): HomeSettingsNow = HomeSettingsNow(
        homeColumns = store.now(S.HOME_COLUMNS),
        externalAppsEnabled = store.now(S.EXTERNAL_APPS_ENABLED),
        visibleApps = store.now(S.VISIBLE_APPS),
        favoriteApps = store.now(S.FAVORITE_APPS),
        phoneAppEnabled = store.now(S.PHONE_APP_ENABLED),
        smsAppEnabled = store.now(S.SMS_APP_ENABLED),
        cameraAppEnabled = store.now(S.CAMERA_APP_ENABLED)
    )

    companion object {
        const val DEFAULT_PIN = "1234"
        const val FIXED_MASTER_PIN = "847291"
        const val LEGACY_MASTER_PIN = "9756"
        const val MAX_FAILED_ATTEMPTS = 5
        /** SEC-06: the first lockout's duration; later ones escalate, see [PinLockoutPolicy]. */
        const val LOCKOUT_DURATION_MS = PinLockoutPolicy.BASE_LOCKOUT_MS

        fun hashPinWithSalt(pin: String, saltHex: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val input = "$saltHex$pin".toByteArray(Charsets.UTF_8)
            val hashBytes = digest.digest(input)
            return hashBytes.joinToString("") { "%02x".format(it) }
        }

        fun generateRandomSalt(): String {
            val salt = ByteArray(16).apply { SecureRandom().nextBytes(this) }
            return salt.joinToString("") { "%02x".format(it) }
        }
    }

    // -------------------------------------------------------------------------------------
    // Administrator PIN & Rate Limiting
    // -------------------------------------------------------------------------------------

    @Volatile
    private var failedAttempts = store.now(S.PIN_FAILED_ATTEMPTS)

    /** The remaining-duration/anchor/streak triple a lockout is tracked as; see [PinLockoutPolicy]. */
    private data class LockoutState(
        val remainingAtAnchorMs: Long,
        val anchorElapsedRealtimeMs: Long,
        val streak: Int
    )

    /**
     * The lockout state this process is sure about, or null when only the store knows.
     *
     * It used to be a plain Long deadline combined with the stored value as `maxOf(inMemory,
     * stored)`. The max was there so a lockout survives a restart, but it also made a lockout
     * impossible to clear: `store.set` returns before the store's cached snapshot is refreshed, so
     * for a moment after clearing, `store.now` still reported the old deadline and the max
     * resurrected it. That moment is exactly the master-PIN rescue -- the caregiver enters the
     * rescue PIN, it is accepted, and the device reports itself still locked.
     *
     * Null means "this process has not decided", so a fresh instance still inherits the persisted
     * state and the restart guarantee is unchanged.
     */
    @Volatile
    private var lockoutState: LockoutState? = null

    private fun currentLockoutState(): LockoutState = lockoutState ?: LockoutState(
        remainingAtAnchorMs = store.now(S.PIN_LOCKOUT_REMAINING_MS),
        anchorElapsedRealtimeMs = store.now(S.PIN_LOCKOUT_ANCHOR_ELAPSED_MS),
        streak = store.now(S.PIN_LOCKOUT_STREAK)
    )

    /**
     * SEC-06: how much of the lockout is left right now, in `elapsedRealtime` terms.
     *
     * Neither a reboot nor a wall-clock edit can move this backward: see [PinLockoutPolicy] for
     * why a remaining-duration-plus-anchor pair survives both where a target instant would not.
     */
    private fun remainingLockoutMs(): Long {
        val state = currentLockoutState()
        return PinLockoutPolicy.remainingMs(
            remainingAtAnchorMs = state.remainingAtAnchorMs,
            anchorElapsedRealtimeMs = state.anchorElapsedRealtimeMs,
            nowElapsedRealtimeMs = elapsedRealtimeMs()
        )
    }

    override fun isLockedOut(): Boolean = remainingLockoutMs() > 0L

    override fun getLockoutRemainingSeconds(): Int {
        val remaining = remainingLockoutMs()
        return if (remaining > 0L) ((remaining + 999L) / 1000L).toInt() else 0
    }

    /**
     * SEC-03: charges a guess abandoned by leaving the PIN screen, on this manager's own scope so
     * the write is not racing the disposal of whatever screen called it. See [ISecurityManager] for
     * the full rationale; a no-op while locked out, so leaving a locked-out screen cannot extend it.
     */
    override fun recordAbandonedAttempt() {
        if (isLockedOut()) return
        scope.launch { recordAttempt(false) }
    }



    private fun clearLockoutInMemory() {
        failedAttempts = 0
        lockoutState = LockoutState(
            remainingAtAnchorMs = 0L,
            anchorElapsedRealtimeMs = elapsedRealtimeMs(),
            streak = 0
        )
    }

    private suspend fun persistClearedLockout() {
        store.set(S.PIN_FAILED_ATTEMPTS, 0)
        store.set(S.PIN_LOCKOUT_REMAINING_MS, 0L)
        store.set(S.PIN_LOCKOUT_ANCHOR_ELAPSED_MS, elapsedRealtimeMs())
        store.set(S.PIN_LOCKOUT_STREAK, 0)
        store.set(S.PIN_LOCKOUT_UNTIL, 0L)
    }

    override fun verifyMasterPin(inputPin: String): Boolean {
        val trimmed = inputPin.trim()
        return trimmed == FIXED_MASTER_PIN || trimmed == LEGACY_MASTER_PIN
    }

    /**
     * Whether [inputPin] is correct, WITHOUT touching the lockout counter.
     *
     * C-24: verifyPin both checks and charges, and callers used it as a pure predicate -- the admin
     * screen called verifyPin(DEFAULT_PIN) on every open just to decide whether to show the
     * "default PIN" banner, and the PIN keypad auto-verified on every keystroke. Each of those
     * charged a failed attempt with no user error at all.
     *
     * The consequence is not a smaller budget for typos: it is an unrecoverable lockout. Once the
     * counter reaches the limit, a 6-digit PIN can never be entered, because its own prefixes are
     * charged before the 6th digit is reachable -- and that swallows the fixed master PIN rescue
     * path too, which is the last way back into a kiosk device.
     */
    override suspend fun checkPin(inputPin: String): Boolean {
        val trimmed = inputPin.trim()
        if (verifyMasterPin(trimmed)) return true
        if (isLockedOut()) return false

        val storedHash = store.read(S.PIN_HASH)
        val storedSalt = store.read(S.PIN_SALT)
        return if (storedHash != null && storedSalt != null) {
            hashPinWithSalt(trimmed, storedSalt).equals(storedHash, ignoreCase = true)
        } else {
            trimmed == DEFAULT_PIN
        }
    }

    /**
     * Whether the PIN is still the factory default, without charging an attempt.
     *
     * Deliberately not `store.read(PIN_HASH) == null`: an admin who explicitly re-sets the PIN to
     * 1234 does have a hash, and the warning banner must still appear for exactly that
     * configuration.
     */
    override suspend fun isPinDefaultValue(): Boolean {
        val storedHash = store.read(S.PIN_HASH) ?: return true
        val storedSalt = store.read(S.PIN_SALT) ?: return true
        return hashPinWithSalt(DEFAULT_PIN, storedSalt).equals(storedHash, ignoreCase = true)
    }

    /** Charges the outcome of a REAL submission to the rate limiter. */
    override suspend fun recordAttempt(success: Boolean) {
        if (success) {
            clearLockoutInMemory()
            persistClearedLockout()
            return
        }
        failedAttempts = maxOf(failedAttempts, store.read(S.PIN_FAILED_ATTEMPTS)) + 1
        store.set(S.PIN_FAILED_ATTEMPTS, failedAttempts)
        if (failedAttempts >= MAX_FAILED_ATTEMPTS) {
            // SEC-06: each lockout that fires without an intervening success escalates the next
            // one -- 30 s, 60 s, 120 s, ... capped at 30 min -- instead of repeating the same fixed
            // 30 s forever. A success anywhere (recordAttempt(true), above) resets the streak to 0.
            val streak = maxOf(lockoutState?.streak ?: 0, store.read(S.PIN_LOCKOUT_STREAK)) + 1
            val durationMs = PinLockoutPolicy.lockoutDurationForStreak(streak)
            val anchor = elapsedRealtimeMs()
            lockoutState = LockoutState(
                remainingAtAnchorMs = durationMs,
                anchorElapsedRealtimeMs = anchor,
                streak = streak
            )
            store.set(S.PIN_LOCKOUT_REMAINING_MS, durationMs)
            store.set(S.PIN_LOCKOUT_ANCHOR_ELAPSED_MS, anchor)
            store.set(S.PIN_LOCKOUT_STREAK, streak)
            // Kept for backward compatibility only; see the field's doc for why it is no longer
            // read to decide whether the device is locked out.
            store.set(S.PIN_LOCKOUT_UNTIL, wallClockMs() + durationMs)
        }
    }

    /**
     * Checks [inputPin] AND charges the result to the rate limiter. The real submission path.
     *
     * M-04: this used to restate the whole of [checkPin] and the whole of [recordAttempt] inline,
     * so the hashing rule, the default-PIN fallback and the lockout arithmetic each existed twice.
     * The two orderings that are NOT simply "check then charge" are the reason it drifted, and
     * they are the only thing this function still says for itself:
     *
     *  - a master rescue PIN is honoured even while locked out, and clears the lockout;
     *  - an attempt made DURING a lockout is refused without being charged, so hammering the
     *    keypad while locked out cannot extend the lockout indefinitely.
     */
    override suspend fun verifyPin(inputPin: String): Boolean {
        if (verifyMasterPin(inputPin.trim())) {
            recordAttempt(true)
            return true
        }
        if (isLockedOut()) return false

        val isValid = checkPin(inputPin)
        recordAttempt(isValid)
        return isValid
    }

    override suspend fun setPin(newPin: String) {
        val newSalt = generateRandomSalt()
        val newHash = hashPinWithSalt(newPin.trim(), newSalt)

        store.edit { prefs ->
            S.PIN_SALT.write(prefs, newSalt)
            S.PIN_HASH.write(prefs, newHash)
        }
    }

    // -------------------------------------------------------------------------------------
    // Settings delegations to catalog
    // -------------------------------------------------------------------------------------

    override val isOnboardingCompleted: Flow<Boolean> = store.flow(S.ONBOARDING_COMPLETED)
    override suspend fun setOnboardingCompleted(completed: Boolean) = store.set(S.ONBOARDING_COMPLETED, completed)

    override val isWhitelistEnabled: Flow<Boolean> = store.flow(S.WHITELIST_ENABLED)
    override suspend fun setWhitelistEnabled(enabled: Boolean) = store.set(S.WHITELIST_ENABLED, enabled)

    override val isTtsAutoReadEnabled: Flow<Boolean> = store.flow(S.TTS_AUTO_READ)
    override suspend fun setTtsAutoReadEnabled(enabled: Boolean) = store.set(S.TTS_AUTO_READ, enabled)

    override val isButtonClickSoundEnabled: Flow<Boolean> = store.flow(S.BUTTON_CLICK_SOUND_ENABLED)
    override suspend fun setButtonClickSoundEnabled(enabled: Boolean) = store.set(S.BUTTON_CLICK_SOUND_ENABLED, enabled)
    override fun isButtonClickSoundEnabledNow(): Boolean = store.now(S.BUTTON_CLICK_SOUND_ENABLED)

    override val isAutoBrightness: Flow<Boolean> = store.flow(S.AUTO_BRIGHTNESS)
    override suspend fun setAutoBrightness(enabled: Boolean) = store.set(S.AUTO_BRIGHTNESS, enabled)

    override val screenBrightnessLevel: Flow<Float> = store.flow(S.BRIGHTNESS_LEVEL)
    override suspend fun setScreenBrightnessLevel(level: Float) = store.set(S.BRIGHTNESS_LEVEL, level.coerceIn(0.15f, 1f))

    override val isKioskEnabled: Flow<Boolean> = store.flow(S.KIOSK_ENABLED)
    override suspend fun setKioskEnabled(enabled: Boolean) = store.set(S.KIOSK_ENABLED, enabled)

    override val isPinningEnabled: Flow<Boolean> = store.flow(S.PINNING_ENABLED)
    override suspend fun setPinningEnabled(enabled: Boolean) = store.set(S.PINNING_ENABLED, enabled)

    override val isExternalAppsEnabled: Flow<Boolean> = store.flow(S.EXTERNAL_APPS_ENABLED)
    override suspend fun setExternalAppsEnabled(enabled: Boolean) = store.set(S.EXTERNAL_APPS_ENABLED, enabled)

    override val homeColumns: Flow<Int> = store.flow(S.HOME_COLUMNS)
    override suspend fun setHomeColumns(columns: Int) = store.set(S.HOME_COLUMNS, columns)

    override val visibleApps: Flow<Set<String>> = store.flow(S.VISIBLE_APPS)
    override suspend fun setVisibleApps(packages: Set<String>) = store.set(S.VISIBLE_APPS, packages)

    override val favoriteApps: Flow<List<String>> = store.flow(S.FAVORITE_APPS)
    override suspend fun setFavoriteApps(packages: List<String>) = store.set(S.FAVORITE_APPS, packages)

    override val callHistoryViewedAt: Flow<Long> = store.flow(S.CALL_HISTORY_VIEWED_AT)
    override suspend fun setCallHistoryViewedAt(timestamp: Long) = store.set(S.CALL_HISTORY_VIEWED_AT, timestamp)
    override fun callHistoryViewedAtNow(): Long = store.now(S.CALL_HISTORY_VIEWED_AT)

    override val messagesViewedAt: Flow<Long> = store.flow(S.MESSAGES_VIEWED_AT)
    override fun messagesViewedAtNow(): Long = store.now(S.MESSAGES_VIEWED_AT)

    override fun exchangeSeenGrantedPermissions(current: Set<String>): Set<String> {
        val previous = store.now(S.GRANTED_PERMISSIONS_SEEN)
        // A-17: a revoked permission stays in the record until it is granted again. Overwriting
        // the record with the current grants reported "Camera revoked" exactly once: the next
        // resume (a submenu, a trip to App settings without fixing it) compared against a record
        // that no longer had it, and the warning was gone while the permission was still missing.
        val next = previous + current
        if (previous != next) {
            scope.launch { store.set(S.GRANTED_PERMISSIONS_SEEN, next) }
        }
        return previous
    }
    override suspend fun setMessagesViewedAt(timestamp: Long) = store.set(S.MESSAGES_VIEWED_AT, timestamp)

    override val isPhoneAppEnabled: Flow<Boolean> = store.flow(S.PHONE_APP_ENABLED)
    override suspend fun setPhoneAppEnabled(enabled: Boolean) = store.set(S.PHONE_APP_ENABLED, enabled)

    override val isSmsAppEnabled: Flow<Boolean> = store.flow(S.SMS_APP_ENABLED)
    override suspend fun setSmsAppEnabled(enabled: Boolean) = store.set(S.SMS_APP_ENABLED, enabled)

    override val isCameraAppEnabled: Flow<Boolean> = store.flow(S.CAMERA_APP_ENABLED)
    override suspend fun setCameraAppEnabled(enabled: Boolean) = store.set(S.CAMERA_APP_ENABLED, enabled)

    override val isCalmaWaEnabled: Flow<Boolean> = store.flow(S.CALMA_WA_ENABLED)
    override suspend fun setCalmaWaEnabled(enabled: Boolean) = store.set(S.CALMA_WA_ENABLED, enabled)

    override val isCalmaWaVideoCallsEnabled: Flow<Boolean> = store.flow(S.CALMA_WA_VIDEO_CALLS_ENABLED)
    override suspend fun setCalmaWaVideoCallsEnabled(enabled: Boolean) = store.set(S.CALMA_WA_VIDEO_CALLS_ENABLED, enabled)

    override val isCalmaWaAudioCallsEnabled: Flow<Boolean> = store.flow(S.CALMA_WA_AUDIO_CALLS_ENABLED)
    override suspend fun setCalmaWaAudioCallsEnabled(enabled: Boolean) = store.set(S.CALMA_WA_AUDIO_CALLS_ENABLED, enabled)

    override val isOnlyFavoritesEnabled: Flow<Boolean> = store.flow(S.ONLY_FAVORITES)
    override fun isOnlyFavoritesEnabledNow(): Boolean = store.now(S.ONLY_FAVORITES)
    override suspend fun setOnlyFavoritesEnabled(enabled: Boolean) = store.set(S.ONLY_FAVORITES, enabled)

    override val isLockscreenEnabled: Flow<Boolean> = store.flow(S.LOCKSCREEN_ENABLED)
    override suspend fun setLockscreenEnabled(enabled: Boolean) = store.set(S.LOCKSCREEN_ENABLED, enabled)

    override val isAddContactEnabled: Flow<Boolean> = store.flow(S.ADD_CONTACT_ENABLED)
    override fun isAddContactEnabledNow(): Boolean = store.now(S.ADD_CONTACT_ENABLED)
    override suspend fun setAddContactEnabled(enabled: Boolean) = store.set(S.ADD_CONTACT_ENABLED, enabled)

    override val isTemporarySilenceButtonEnabled: Flow<Boolean> = store.flow(S.TEMP_SILENCE_BUTTON_ENABLED)
    override suspend fun setTemporarySilenceButtonEnabled(enabled: Boolean) = store.set(S.TEMP_SILENCE_BUTTON_ENABLED, enabled)

    override val isKeypadDialEnabled: Flow<Boolean> = store.flow(S.KEYPAD_DIAL_ENABLED)
    override fun isKeypadDialEnabledNow(): Boolean = store.now(S.KEYPAD_DIAL_ENABLED)
    override suspend fun setKeypadDialEnabled(enabled: Boolean) = store.set(S.KEYPAD_DIAL_ENABLED, enabled)

    override val updatesUrl: Flow<String> = store.flow(S.UPDATES_URL)
    override suspend fun setUpdatesUrl(url: String) = store.set(S.UPDATES_URL, url)

    override val isAutoCheckUpdatesEnabled: Flow<Boolean> = store.flow(S.AUTO_CHECK_UPDATES)
    override suspend fun setAutoCheckUpdatesEnabled(enabled: Boolean) = store.set(S.AUTO_CHECK_UPDATES, enabled)

    override val is24HourFormat: Flow<Boolean> = store.flow(S.FORMAT_24H)
    override suspend fun set24HourFormat(is24Hour: Boolean) = store.set(S.FORMAT_24H, is24Hour)

    override val isDarkTheme: Flow<Boolean> = store.flow(S.DARK_THEME)
    override suspend fun setDarkTheme(enabled: Boolean) = store.set(S.DARK_THEME, enabled)

    override val isQrProvisioned: Flow<Boolean> = store.flow(S.QR_PROVISIONED)
    override suspend fun setQrProvisioned(value: Boolean) = store.set(S.QR_PROVISIONED, value)

    override val isFirstConfigCompleted: Flow<Boolean> = store.flow(S.FIRST_CONFIG_COMPLETED)
    override suspend fun setFirstConfigCompleted(value: Boolean) = store.set(S.FIRST_CONFIG_COMPLETED, value)

    override val appliedPoliciesVersion: Flow<Int> = store.flow(S.APPLIED_POLICIES_VERSION)
    override suspend fun setAppliedPoliciesVersion(version: Int) = store.set(S.APPLIED_POLICIES_VERSION, version)

    override val launchCount: Flow<Int> = store.flow(S.LAUNCH_COUNT)
    override suspend fun incrementLaunchCount(): Int = store.update(S.LAUNCH_COUNT) { it + 1 }

    override fun ringVolumeLevelNow(): Int? = store.now(S.RING_VOLUME)
    override fun voiceVolumeLevelNow(): Int? = store.now(S.VOICE_VOLUME)
    override fun notifVolumeLevelNow(): Int? = store.now(S.NOTIF_VOLUME)

    override val ringVolumeLevel: Flow<Int?> = store.flow(S.RING_VOLUME)
    override suspend fun setRingVolumeLevel(level: Int) = store.set(S.RING_VOLUME, level)

    override val voiceVolumeLevel: Flow<Int?> = store.flow(S.VOICE_VOLUME)
    override suspend fun setVoiceVolumeLevel(level: Int) = store.set(S.VOICE_VOLUME, level)

    override val notifVolumeLevel: Flow<Int?> = store.flow(S.NOTIF_VOLUME)
    override suspend fun setNotifVolumeLevel(level: Int) = store.set(S.NOTIF_VOLUME, level)

    override val ringtoneUri: Flow<String?> = store.flow(S.RINGTONE_URI)
    override suspend fun setRingtoneUri(uri: String?) = store.set(S.RINGTONE_URI, uri)

    override val notificationToneUri: Flow<String?> = store.flow(S.NOTIFICATION_TONE_URI)
    override suspend fun setNotificationToneUri(uri: String?) = store.set(S.NOTIFICATION_TONE_URI, uri)

    override val vibrateOnNotifications: Flow<Boolean> = store.flow(S.VIBRATE_ON_NOTIFICATIONS)
    override suspend fun setVibrateOnNotifications(enabled: Boolean) = store.set(S.VIBRATE_ON_NOTIFICATIONS, enabled)

    override val autoHandsfreeEnabled: Flow<Boolean> = store.flow(S.AUTO_HANDSFREE_ENABLED)
    override suspend fun setAutoHandsfreeEnabled(enabled: Boolean) = store.set(S.AUTO_HANDSFREE_ENABLED, enabled)

    override val userCanToggleHandsfree: Flow<Boolean> = store.flow(S.USER_CAN_TOGGLE_HANDSFREE)
    override suspend fun setUserCanToggleHandsfree(enabled: Boolean) = store.set(S.USER_CAN_TOGGLE_HANDSFREE, enabled)

    override val callFilterMode: Flow<CallFilterMode> = store.flow(S.CALL_FILTER_MODE)
        .map { modeName ->
            try {
                CallFilterMode.valueOf(modeName)
            } catch (e: IllegalArgumentException) {
                CallFilterMode.ALL
            }
        }
    override suspend fun setCallFilterMode(mode: CallFilterMode) = store.set(S.CALL_FILTER_MODE, mode.name)

    override fun autoHandsfreeEnabledNow(): Boolean = store.now(S.AUTO_HANDSFREE_ENABLED)

    override fun callFilterModeNow(): CallFilterMode = try {
        CallFilterMode.valueOf(store.now(S.CALL_FILTER_MODE))
    } catch (e: IllegalArgumentException) {
        CallFilterMode.ALL
    }

    override val callFilterBypassUntil: Flow<Long> = store.flow(S.CALL_FILTER_BYPASS_UNTIL)
    override fun callFilterBypassUntilNow(): Long = store.now(S.CALL_FILTER_BYPASS_UNTIL)
    override suspend fun setCallFilterBypassUntil(epochMs: Long) = store.set(S.CALL_FILTER_BYPASS_UNTIL, epochMs)

    override val antiScamWarningEnabled: Flow<Boolean> = store.flow(S.ANTI_SCAM_WARNING_ENABLED)
    override fun antiScamWarningEnabledNow(): Boolean = store.now(S.ANTI_SCAM_WARNING_ENABLED)
    override suspend fun setAntiScamWarningEnabled(enabled: Boolean) = store.set(S.ANTI_SCAM_WARNING_ENABLED, enabled)

    override val secretFamilyWord: Flow<String> = store.flow(S.SECRET_FAMILY_WORD)
    override fun secretFamilyWordNow(): String = store.now(S.SECRET_FAMILY_WORD)
    override suspend fun setSecretFamilyWord(word: String) = store.set(S.SECRET_FAMILY_WORD, word)

    override val sensitiveAppsCallGuard: Flow<Set<String>> = store.flow(S.SENSITIVE_APPS_CALL_GUARD)
    override fun sensitiveAppsCallGuardNow(): Set<String> = store.now(S.SENSITIVE_APPS_CALL_GUARD)
    override suspend fun setSensitiveAppsCallGuard(packages: Set<String>) = store.set(S.SENSITIVE_APPS_CALL_GUARD, packages)

    override val smsAntiSmishingEnabled: Flow<Boolean> = store.flow(S.SMS_ANTI_SMISHING_ENABLED)
    override fun smsAntiSmishingEnabledNow(): Boolean = store.now(S.SMS_ANTI_SMISHING_ENABLED)
    override suspend fun setSmsAntiSmishingEnabled(enabled: Boolean) = store.set(S.SMS_ANTI_SMISHING_ENABLED, enabled)

    override val autoAnswerEnabled: Flow<Boolean> = store.flow(S.AUTO_ANSWER_ENABLED)
    override fun autoAnswerEnabledNow(): Boolean = store.now(S.AUTO_ANSWER_ENABLED)
    override suspend fun setAutoAnswerEnabled(enabled: Boolean) = store.set(S.AUTO_ANSWER_ENABLED, enabled)

    override val autoAnswerNumbers: Flow<Set<String>> = store.flow(S.AUTO_ANSWER_NUMBERS)
    override fun autoAnswerNumbersNow(): Set<String> = store.now(S.AUTO_ANSWER_NUMBERS)
    override suspend fun setAutoAnswerNumbers(numbers: Set<String>) = store.set(S.AUTO_ANSWER_NUMBERS, numbers)

    // Sensor Tolerances
    override val isWaveToWakeEnabled: Flow<Boolean> = store.flow(S.SENSOR_WAVE_TO_WAKE_ENABLED)
    override suspend fun setWaveToWakeEnabled(enabled: Boolean) = store.set(S.SENSOR_WAVE_TO_WAKE_ENABLED, enabled)

    override val isPocketProtectionEnabled: Flow<Boolean> = store.flow(S.SENSOR_POCKET_PROTECTION_ENABLED)
    override suspend fun setPocketProtectionEnabled(enabled: Boolean) = store.set(S.SENSOR_POCKET_PROTECTION_ENABLED, enabled)

    override val waveMinMs: Flow<Int> = store.flow(S.SENSOR_WAVE_MIN_MS)
    override val waveMaxMs: Flow<Int> = store.flow(S.SENSOR_WAVE_MAX_MS)
    override val liftYMin: Flow<Float> = store.flow(S.SENSOR_LIFT_Y_MIN)
    override val liftMotionThreshold: Flow<Float> = store.flow(S.SENSOR_LIFT_MOTION_THRESHOLD)
    override val screenOffCooldownMs: Flow<Int> = store.flow(S.SENSOR_SCREEN_OFF_COOLDOWN_MS)

    override suspend fun updateSensorTolerances(
        waveMin: Int,
        waveMax: Int,
        liftY: Float,
        liftMotion: Float,
        cooldownMs: Int
    ) = store.apply(
        mapOf(
            S.SENSOR_WAVE_MIN_MS to waveMin,
            S.SENSOR_WAVE_MAX_MS to waveMax,
            S.SENSOR_LIFT_Y_MIN to liftY,
            S.SENSOR_LIFT_MOTION_THRESHOLD to liftMotion,
            S.SENSOR_SCREEN_OFF_COOLDOWN_MS to cooldownMs
        )
    )

    override val isGalleryAppEnabled: Flow<Boolean> = store.flow(S.GALLERY_APP_ENABLED)
    override suspend fun setGalleryAppEnabled(enabled: Boolean) = store.set(S.GALLERY_APP_ENABLED, enabled)

    override val isContactsAppEnabled: Flow<Boolean> = store.flow(S.CONTACTS_APP_ENABLED)
    override suspend fun setContactsAppEnabled(enabled: Boolean) = store.set(S.CONTACTS_APP_ENABLED, enabled)

    override val isUserIdentityAppEnabled: Flow<Boolean> = store.flow(S.USER_IDENTITY_APP_ENABLED)
    override suspend fun setUserIdentityAppEnabled(enabled: Boolean) = store.set(S.USER_IDENTITY_APP_ENABLED, enabled)

    override val userIdentityName: Flow<String> = store.flow(S.USER_IDENTITY_NAME)
    override suspend fun setUserIdentityName(name: String) = store.set(S.USER_IDENTITY_NAME, name)

    override val userIdentityAddress: Flow<String> = store.flow(S.USER_IDENTITY_ADDRESS)
    override suspend fun setUserIdentityAddress(address: String) = store.set(S.USER_IDENTITY_ADDRESS, address)

    override val isSosButtonEnabled: Flow<Boolean> = store.flow(S.SOS_BUTTON_ENABLED)
    override suspend fun setSosButtonEnabled(enabled: Boolean) = store.set(S.SOS_BUTTON_ENABLED, enabled)

    override val userIdentityContactsJson: Flow<String> = store.flow(S.USER_IDENTITY_CONTACTS)
    override fun userIdentityContactsJsonNow(): String = store.now(S.USER_IDENTITY_CONTACTS)
    override suspend fun setUserIdentityContactsJson(json: String) = store.set(S.USER_IDENTITY_CONTACTS, json)

    override val isCalmaMapAppEnabled: Flow<Boolean> = store.flow(S.CALMA_MAP_APP_ENABLED)
    override suspend fun setCalmaMapAppEnabled(enabled: Boolean) = store.set(S.CALMA_MAP_APP_ENABLED, enabled)
}
