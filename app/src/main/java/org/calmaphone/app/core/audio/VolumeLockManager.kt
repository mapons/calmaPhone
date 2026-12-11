package org.calmaphone.app.core.audio

import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.UserManager
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import org.calmaphone.app.core.admin.LauncherDeviceAdminReceiver
import org.calmaphone.app.core.contracts.IPinSecurityManager
import org.calmaphone.app.core.policy.AudioRecovery
import org.calmaphone.app.core.policy.SoundState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class VolumeLockManager(
    private val context: Context,
    private val adminComponent: ComponentName,
    private val pinSecurityManager: IPinSecurityManager? = null,
    private val settingsStore: org.calmaphone.app.core.settings.SettingsStore? = null,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val coroutineScope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
) {

    private val store: org.calmaphone.app.core.settings.SettingsStore?
        get() = settingsStore ?: (context.applicationContext as? org.calmaphone.app.core.di.AppContainerProvider)?.container?.settingsStore

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

    private var temporarySilenceJob: Job? = null

    @Volatile
    internal var lastPersistJob: Job? = null
        private set

    suspend fun awaitPersistence() {
        lastPersistJob?.join()
    }

    var isLockActive = true

    private var targetRingVolume: Int? = null
    private var targetVoiceVolume: Int? = null
    private var targetNotifVolume: Int? = null

    private val _isSilentOrDndActive = MutableStateFlow(false)
    val isSilentOrDndActive: StateFlow<Boolean> = _isSilentOrDndActive.asStateFlow()

    /**
     * Sound state published to UI, indicating whether phone is normal, temporarily silenced,
     * or muted without recovery capability.
     */
    private val _soundState = MutableStateFlow(SoundState.NORMAL)
    val soundState: StateFlow<SoundState> = _soundState.asStateFlow()

    /** Tracks if the last attempt to restore volume failed. */
    @Volatile
    private var lastRecoveryFailed = false

    private val _temporarySilenceRemainingMinutes = MutableStateFlow<Int?>(null)
    val temporarySilenceRemainingMinutes: StateFlow<Int?> = _temporarySilenceRemainingMinutes.asStateFlow()

    /** Absolute instant the temporary silence ends, or null when none is active. */
    @Volatile
    private var temporarySilenceDeadline: Long? = null

    init {
        pinSecurityManager?.let { psm ->
            // The collectors below run on Dispatchers.Main and cannot have delivered anything by
            // the time startEnforcement() runs on the same thread, so the first enforcement saw
            // null targets and restoreStream() treated null as "maximum": every process start
            // forced ring, voice and notification to 100 % until the next enforcement, whatever
            // the caregiver had configured. Seed the targets from the synchronous snapshot first.
            targetRingVolume = psm.ringVolumeLevelNow()
            targetVoiceVolume = psm.voiceVolumeLevelNow()
            targetNotifVolume = psm.notifVolumeLevelNow()
            coroutineScope.launch {
                psm.ringVolumeLevel.collect {
                    targetRingVolume = it
                }
            }
            coroutineScope.launch {
                psm.voiceVolumeLevel.collect {
                    targetVoiceVolume = it
                }
            }
            coroutineScope.launch {
                psm.notifVolumeLevel.collect {
                    targetNotifVolume = it
                }
            }
        }

        // T-133: Restore persisted temporary silence across process death synchronously.
        val s = store
        val persistedUntil = s?.now(org.calmaphone.app.core.settings.SettingsCatalog.TEMPORARY_SILENCE_UNTIL) ?: 0L
        val now = clock()
        if (persistedUntil > 0L) {
            if (persistedUntil > now) {
                val remainingMs = persistedUntil - now
                val remainingMinutes = ((remainingMs + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
                temporarySilenceDeadline = persistedUntil
                _temporarySilenceRemainingMinutes.value = remainingMinutes
                applyDeviceOwnerRestriction(false)
                startSilenceCountdown(persistedUntil)
                checkAudioState()
                Log.i(TAG, "Restored active temporary silence from persistence: $remainingMinutes minutes remaining")
            } else {
                Log.i(TAG, "Persisted temporary silence has expired -> restoring sound immediately")
                lastPersistJob = coroutineScope.launch(Dispatchers.IO) {
                    s?.set(org.calmaphone.app.core.settings.SettingsCatalog.TEMPORARY_SILENCE_UNTIL, 0L)
                }
                applyDeviceOwnerRestriction(true)
                enforceVolume()
            }
        }
    }

    /**
     * U-15: decided by a WALL-CLOCK deadline, not by a countdown coroutine.
     *
     * The countdown was a loop of delay(60_000). That clock does not advance while the device is in
     * Doze, so a 15-minute silence granted at bedtime could still be in force the next morning --
     * the phone silently unreachable for hours, which is the one failure this product must not
     * have. The deadline is absolute, so the silence ends when it says it does regardless of what
     * the process was doing.
     */
    fun isTemporarySilenceActive(): Boolean {
        val deadline = temporarySilenceDeadline ?: return false
        if (clock() >= deadline) {
            // Expired while nothing was running. Restore on the spot.
            cancelTemporarySilence()
            return false
        }
        return true
    }

    // Breaks feedback loop with system. On OEM skins like MIUI, RING and NOTIFICATION streams
    // are coupled: modifying one moves the other, triggering VOLUME_CHANGED in an infinite loop.
    // During and immediately after enforcement, ignore VOLUME_CHANGED events caused by our own app.
    @Volatile
    private var suppressEventsUntil = 0L

    // Group rapid bursts of VOLUME_CHANGED events into a single enforcement pass.
    private val enforceHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val enforceRunnable = Runnable { enforceVolume() }

    /** T-142 / T-214: whether a DND restore actually took, read once the platform has applied it. */
    private val dndVerification = Runnable {
        // An authorised temporary silence started in the meantime sets DND on purpose.
        if (isTemporarySilenceActive()) return@Runnable
        if (notificationManager.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) {
            lastRecoveryFailed = true
            Log.w(TAG, "DND filter remains active after restore attempt (Android 15+ user-rule restriction or system policy)")
            checkAudioState()
        }
    }

    private fun requestEnforcement() {
        enforceHandler.removeCallbacks(enforceRunnable)
        enforceHandler.postDelayed(enforceRunnable, 250)
    }

    private val audioReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, intent: Intent?) {
            // Ignore volume changes provoked by our own enforcement
            if (android.os.SystemClock.elapsedRealtime() < suppressEventsUntil) return
            if (isLockActive && !isTemporarySilenceActive()) {
                checkAudioState()
                requestEnforcement()
            }
        }
    }

    @Volatile
    private var isReceiverRegistered = false

    fun startEnforcement() {
        applyDeviceOwnerRestriction(true)
        checkAudioState()
        enforceVolume()
        if (isReceiverRegistered) return
        try {
            val filter = IntentFilter().apply {
                addAction("android.media.VOLUME_CHANGED_ACTION")
                addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
                addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
                addAction(NotificationManager.ACTION_NOTIFICATION_POLICY_ACCESS_GRANTED_CHANGED)
            }
            ContextCompat.registerReceiver(context, audioReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            isReceiverRegistered = true
            Log.d(TAG, "VolumeLockManager started and monitoring volume, silent mode, and DND")
        } catch (e: Exception) {
            Log.e(TAG, "Error registering volume/silence receiver", e)
        }
    }

    fun stopEnforcement() {
        applyDeviceOwnerRestriction(false)
        enforceHandler.removeCallbacks(enforceRunnable)
        enforceHandler.removeCallbacks(dndVerification)
        temporarySilenceJob?.cancel()
        temporarySilenceJob = null
        if (isReceiverRegistered) {
            try {
                context.unregisterReceiver(audioReceiver)
            } catch (e: Exception) {
                Log.d(TAG, "Audio receiver already unregistered or not registered", e)
            } finally {
                isReceiverRegistered = false
            }
        }
    }

    fun isDndAccessGranted(): Boolean = notificationManager.isNotificationPolicyAccessGranted

    fun openDndSettings(caller: Context = context) {
        val targetAction = if (isDndAccessGranted()) {
            Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS
        } else {
            Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS
        }
        try {
            val intent = Intent(targetAction).apply {
                if (caller !is android.app.Activity) {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
            }
            caller.startActivity(intent)
            Log.d(TAG, "Launched $targetAction from ${caller.javaClass.simpleName}")
        } catch (e: Exception) {
            Log.e(TAG, "Error opening DND settings ($targetAction), falling back to sound settings", e)
            try {
                val fallback = Intent(Settings.ACTION_SOUND_SETTINGS).apply {
                    if (caller !is android.app.Activity) {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                }
                caller.startActivity(fallback)
            } catch (e2: Exception) {
                Log.e(TAG, "Error opening sound fallback", e2)
            }
        }
    }

    /** Refreshes published sound state without modifying system settings. */
    fun refreshSoundState() = checkAudioState()

    private fun checkAudioState() {
        val isRingerSilent = audioManager.ringerMode != AudioManager.RINGER_MODE_NORMAL
        val isDndActive =
            notificationManager.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
        _isSilentOrDndActive.value = isRingerSilent || isDndActive
        _soundState.value = AudioRecovery.evaluate(
            ringerNormal = !isRingerSilent,
            noDndFilter = !isDndActive,
            dndGranted = isDndAccessGranted(),
            temporarySilence = isTemporarySilenceActive(),
            lastRecoveryFailed = lastRecoveryFailed
        )
    }

    fun silenceTemporarily(durationMinutes: Int): Boolean {
        if (durationMinutes <= 0) return false

        // On Android N+ changing ringer mode to vibrate/silent requires DND access
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && !isDndAccessGranted()) {
            Log.w(TAG, "Cannot activate temporary silence: notification policy access (DND) not granted")
            checkAudioState()
            return false
        }

        // Try setting to vibrate or silent
        var modeApplied = false
        try {
            if (audioManager.ringerMode != AudioManager.RINGER_MODE_VIBRATE) {
                audioManager.ringerMode = AudioManager.RINGER_MODE_VIBRATE
            }
            modeApplied = true
        } catch (e: Exception) {
            Log.e(TAG, "Error setting temporary vibrate mode", e)
        }

        if (!modeApplied) {
            checkAudioState()
            return false
        }

        temporarySilenceJob?.cancel()
        val now = clock()
        val deadline = now + durationMinutes * 60_000L
        temporarySilenceDeadline = deadline
        _temporarySilenceRemainingMinutes.value = durationMinutes
        Log.i(TAG, "Starting temporary silence for $durationMinutes minutes")

        store?.let { s ->
            lastPersistJob = coroutineScope.launch(Dispatchers.IO) {
                s.set(org.calmaphone.app.core.settings.SettingsCatalog.TEMPORARY_SILENCE_UNTIL, deadline)
            }
        }

        // Temporarily disable volume restriction in Device Owner
        applyDeviceOwnerRestriction(false)

        checkAudioState()

        startSilenceCountdown(deadline)
        return true
    }

    private fun startSilenceCountdown(deadline: Long) {
        temporarySilenceJob?.cancel()
        temporarySilenceJob = coroutineScope.launch {
            try {
                while (isActive) {
                    val currentDeadline = temporarySilenceDeadline ?: break
                    val remainingMs = currentDeadline - clock()
                    if (remainingMs <= 0) break
                    if (!isActive || temporarySilenceDeadline == null) break
                    _temporarySilenceRemainingMinutes.value =
                        ((remainingMs + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
                    delay(minOf(60_000L, remainingMs))
                }
                if (isActive && temporarySilenceDeadline != null) {
                    Log.i(TAG, "Temporary silence expired -> Restoring configured volumes")
                    cancelTemporarySilence()
                }
            } finally {
                if (temporarySilenceDeadline == null) {
                    _temporarySilenceRemainingMinutes.value = null
                }
            }
        }
    }

    fun cancelTemporarySilence() {
        temporarySilenceDeadline = null
        temporarySilenceJob?.cancel()
        temporarySilenceJob = null
        _temporarySilenceRemainingMinutes.value = null
        store?.let { s ->
            lastPersistJob = coroutineScope.launch(Dispatchers.IO) {
                s.set(org.calmaphone.app.core.settings.SettingsCatalog.TEMPORARY_SILENCE_UNTIL, 0L)
            }
        }
        applyDeviceOwnerRestriction(true)
        enforceVolume()
        _temporarySilenceRemainingMinutes.value = null
        Log.i(TAG, "Temporary silence cancelled -> Volumes restored")
    }

    /**
     * Admin adjustment session (sound submenu open).
     * Suspends enforcement while open and lifts DISALLOW_ADJUST_VOLUME so sliders can move.
     * Restores enforcement upon closing.
     */
    /** Force-restores enforcement if an adjustment session is somehow never closed (U-02). */
    private var adminAdjustingWatchdog: kotlinx.coroutines.Job? = null

    fun setAdminAdjusting(active: Boolean) {
        // Idempotent. The caller opens the session from a DisposableEffect AND from a lifecycle
        // observer that replays ON_RESUME the moment it is registered, so it arrives twice -- and
        // the second arrival restarted the watchdog, quietly extending the window in which the
        // phone can be silenced.
        if (active == !isLockActive) return
        adminAdjustingWatchdog?.cancel()
        if (active) {
            isLockActive = false
            applyDeviceOwnerRestriction(false)
            // U-02: no caller may leave the phone silenceable indefinitely. Whatever happens to the
            // screen that opened this session -- a crash, a missed lifecycle callback, a future
            // caller that forgets to close it -- enforcement comes back on its own.
            adminAdjustingWatchdog = coroutineScope.launch {
                kotlinx.coroutines.delay(ADMIN_ADJUSTING_MAX_MS)
                Log.w(TAG, "Admin audio adjustment session exceeded its window; restoring enforcement")
                setAdminAdjusting(false)
            }
            Log.i(TAG, "Admin audio adjustment session STARTED (enforcement suspended)")
        } else {
            isLockActive = true
            if (!isTemporarySilenceActive()) {
                applyDeviceOwnerRestriction(true)
                enforceVolume()
            }
            Log.i(TAG, "Admin audio adjustment session ENDED (enforcement restored)")
        }
    }

    fun updateConfiguredVolumes(ring: Int? = null, voice: Int? = null, notif: Int? = null) {
        ring?.let { targetRingVolume = it }
        voice?.let { targetVoiceVolume = it }
        notif?.let { targetNotifVolume = it }
    }

    fun enforceVolume() {
        if (isTemporarySilenceActive()) {
            Log.d(TAG, "Temporary silence active (${_temporarySilenceRemainingMinutes.value} min remaining), skipping enforcement")
            checkAudioState()
            return
        }

        // Suppression window: ignore subsequent VOLUME_CHANGED events from our own setStreamVolume calls
        suppressEventsUntil = android.os.SystemClock.elapsedRealtime() + 1000

        var couldNotRestore = false

        try {
            checkAudioState()

            // 1. Restore Do Not Disturb (DND) filter if permitted
            if (notificationManager.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) {
                if (notificationManager.isNotificationPolicyAccessGranted) {
                    try {
                        notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                        Log.d(TAG, "DND mode disabled -> Restored to INTERRUPTION_FILTER_ALL")
                    } catch (e: SecurityException) {
                        couldNotRestore = true
                        Log.w(TAG, "DND active and could not be disabled", e)
                    }
                    // T-142: On Android 15+, setInterruptionFilter deactivates the app's implicit rule
                    // but cannot clear DND enabled by user or another app/rule. Detect remaining filter.
                    // T-214 (P-13): checked a moment later, not here. The platform applies the change
                    // asynchronously, so read right away the old filter still showed and a restore
                    // that worked was logged, and briefly published, as a failure.
                    enforceHandler.removeCallbacks(dndVerification)
                    enforceHandler.postDelayed(dndVerification, DND_VERIFY_DELAY_MS)
                } else {
                    couldNotRestore = true
                    Log.w(TAG, "DND active without DND access permission: app cannot disable it")
                }
            }

            // 2. Restore sound mode to NORMAL
            if (audioManager.ringerMode != AudioManager.RINGER_MODE_NORMAL) {
                try {
                    audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
                    Log.d(TAG, "Silent/vibrate mode disabled -> Restored to NORMAL mode")
                } catch (e: SecurityException) {
                    couldNotRestore = true
                    Log.w(TAG, "DND access required to change ringerMode", e)
                }
                if (audioManager.ringerMode != AudioManager.RINGER_MODE_NORMAL) {
                    couldNotRestore = true
                    Log.w(TAG, "Sound mode remains silent after restore attempt")
                }
            }

            // Steps 3-6 are restored INDEPENDENTLY.
            //
            // They used to share one try block with everything above them, so the first stream
            // that refused to move took the rest down with it: a configured notification volume of
            // 0 throws SecurityException on a device without notification-policy access, and the
            // ring and voice streams below it were then never restored at all -- silently, since
            // the only trace was one line in the log. The stream a senior is reached on must not
            // depend on whether an unrelated one could be written.

            // 3. Restore Notification volume to configured level -- BEFORE the ring.
            //
            // T-217 (R-06): Xiaomi (and Samsung, with "use ring volume for notifications") link the
            // two streams: writing one writes the other. Restored after the ring, the notification
            // level dragged the ringer down with it -- a POCO F3 with notifications at 1/15 rang at
            // 1/15 whatever the caregiver set for the ring. The ring is written after it, so it
            // wins; on such a phone notifications then sound at the ring level, the safe side.
            if (!restoreStream("Notification", AudioManager.STREAM_NOTIFICATION, targetNotifVolume, floor = 0)) {
                couldNotRestore = true
            }

            // 4. Restore Ring volume to configured level
            // C-30: floor of 1, matching the voice stream below. A configured ring volume of 0
            // meant enforcement itself set STREAM_RING to zero while it kept ringerMode at NORMAL:
            // the phone reported itself as ringing and made no sound. That is the unreachable-phone
            // state this manager exists to prevent, produced by the manager.
            if (!restoreStream("Ring", AudioManager.STREAM_RING, targetRingVolume, floor = 1)) {
                couldNotRestore = true
            }

            // 5. Restore Voice call volume to configured level -- but not during a call (S-15):
            // the senior may just have turned the call up with the volume keys to hear it.
            if (!isInCall() &&
                !restoreStream("Voice", AudioManager.STREAM_VOICE_CALL, targetVoiceVolume, floor = 1)
            ) {
                couldNotRestore = true
            }

            // 6. Media: keep it AUDIBLE, do not keep it at maximum (F-11).
            //
            // This raised media to the same percentage as the ringer -- 100% by default -- every
            // time the volume lock ran. Media is not the reachability tenet: nobody misses a call
            // because a video was quiet. What it did instead was make every WhatsApp voice note
            // and every video play at full volume with no way to turn it down, because the lock
            // put it straight back. A senior who finds the phone too loud and cannot fix it stops
            // using the part that is too loud.
            //
            // The floor is the part worth keeping: at zero, a voice note from family plays
            // silently and looks broken. So it is lifted only when it is below audible.
            runCatching {
                val maxMusic = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val musicFloor = (maxMusic * MEDIA_AUDIBLE_FLOOR).toInt().coerceAtLeast(1)
                val currentMusic = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                if (currentMusic < musicFloor) {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, musicFloor, 0)
                    Log.d(TAG, "Media volume lifted to the audible floor $musicFloor (was $currentMusic)")
                }
            }.onFailure { Log.w(TAG, "Could not lift the media volume to its audible floor", it) }

        } catch (e: Exception) {
            Log.e(TAG, "Error restoring volume", e)
        } finally {
            lastRecoveryFailed = couldNotRestore
            runCatching { checkAudioState() }
        }
    }

    /**
     * Puts one stream back on its configured level, and says whether it is actually there.
     *
     * Returns false when the write was refused or did not take effect -- which is what
     * [lastRecoveryFailed] and the sound state shown to the caregiver are for. A stream that
     * silently stayed where the user left it is exactly the failure this class exists to catch.
     */
    private fun isInCall(): Boolean = try {
        audioManager.mode == AudioManager.MODE_IN_CALL || audioManager.mode == AudioManager.MODE_IN_COMMUNICATION
    } catch (e: Exception) {
        false
    }

    private fun restoreStream(name: String, stream: Int, configured: Int?, floor: Int): Boolean {
        return try {
            val max = audioManager.getStreamMaxVolume(stream)
            val target = configured?.coerceIn(floor, max) ?: max
            val current = audioManager.getStreamVolume(stream)
            if (current == target) return true
            audioManager.setStreamVolume(stream, target, 0)
            val applied = audioManager.getStreamVolume(stream)
            if (applied == target) {
                Log.d(TAG, "$name volume restored to $target (was $current)")
                true
            } else {
                Log.w(TAG, "$name volume stayed at $applied; $target was refused")
                false
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not restore the $name volume", e)
            false
        }
    }

    private fun applyDeviceOwnerRestriction(disallow: Boolean) {
        try {
            if (dpm.isDeviceOwnerApp(context.packageName)) {
                if (disallow) {
                    // Always unmute master audio before locking volume adjustments so AOSP
                    // never strands the device in a permanently muted state.
                    runCatching { dpm.setMasterVolumeMuted(adminComponent, false) }
                        .onFailure { Log.w(TAG, "Could not ensure master volume unmuted", it) }
                    dpm.addUserRestriction(adminComponent, UserManager.DISALLOW_ADJUST_VOLUME)
                } else {
                    dpm.clearUserRestriction(adminComponent, UserManager.DISALLOW_ADJUST_VOLUME)
                }
                Log.d(TAG, "Restriction DISALLOW_ADJUST_VOLUME set to: $disallow")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Could not enforce volume restriction via Device Owner", e)
        }
    }

    companion object {
        /** An admin volume-adjustment session may never suspend enforcement longer than this. */
        private const val ADMIN_ADJUSTING_MAX_MS = 5 * 60 * 1000L

        /** How long the platform is given to apply a DND change before it is read back (T-214). */
        private const val DND_VERIFY_DELAY_MS = 1000L

        /**
         * The lowest media volume that still counts as audible (F-11).
         *
         * Media is lifted TO this when it is below it, and left alone above it. It is not a
         * target: pinning media to the ringer's level made every voice note play at full volume
         * with no way to turn it down.
         */
        private const val MEDIA_AUDIBLE_FLOOR = 0.35f

        private const val TAG = "VolumeLockManager"
    }
}
