package org.calmaphone.app

import android.os.SystemClock
import android.app.Application
import org.calmaphone.app.core.di.AppContainer
import org.calmaphone.app.core.di.AppContainerProvider
import org.calmaphone.app.core.di.DefaultAppContainer
import org.calmaphone.app.core.policy.Distribution
import org.calmaphone.app.core.telephony.CallStateArbiter
import org.calmaphone.app.core.telephony.model.ActiveCallState
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.calmaphone.app.core.util.runSuspendCatchingNonCancellation
import org.calmaphone.app.core.util.catchSuspendNonCancellation
import org.calmaphone.app.core.util.catchNonCancellation

data class IncomingMessageAlert(
    val senderName: String,
    val senderNumber: String,
    val messageBody: String,
    val timestamp: Long = System.currentTimeMillis()
)

class CalmaLauncherApp : Application(), AppContainerProvider {

    override lateinit var container: AppContainer
        private set

    override val containerOrNull: AppContainer?
        get() = if (::container.isInitialized) container else null

    /**
     * The SMS alert waiting to be shown, or null when there is none.
     *
     * N-01/N-08: this was a replay-less SharedFlow, so an alert emitted while no screen was
     * collecting simply vanished -- which is every time a message arrives with the phone in the
     * senior's pocket. It is state now: the alert waits until a screen shows it and calls
     * [consumeIncomingMessage], so a message that lands while the Activity is stopped is still
     * announced when the phone is picked up.
     */
    private val _pendingIncomingMessage = MutableStateFlow<IncomingMessageAlert?>(null)
    val pendingIncomingMessage: StateFlow<IncomingMessageAlert?> = _pendingIncomingMessage.asStateFlow()

    /** Marks the pending alert as seen. Safe to call when there is none. */
    fun consumeIncomingMessage() {
        _pendingIncomingMessage.value = null
    }

    // Global phone call state delegated to container's TelephonyCallManager
    val callStateFlow: StateFlow<ActiveCallState?>
        get() = container.telephonyCallManager.callStateFlow

    // Long-running core services already started in this process (see ensureCoreServicesRunning)
    @Volatile
    private var coreServicesStarted = false

    // Background scope: for work that does NOT require a Looper (DPM policies)
    private val startupScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.Dispatchers.Default + kotlinx.coroutines.SupervisorJob()
    )

    // Main thread scope: system listener registrations requiring a Looper
    private val mainScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.Dispatchers.Main + kotlinx.coroutines.SupervisorJob()
    )

    /**
     * The scope for background work that outlives whatever started it (M-05).
     *
     * `BroadcastReceiver`s in particular have no lifetime of their own, so they were each doing
     * `CoroutineScope(Dispatchers.IO).launch` -- a scope with no parent that nothing can cancel
     * and no test can wait for. The application's own lifetime is the honest one for that work,
     * and naming it here means there is one of them rather than one per call site.
     */
    val appScope: kotlinx.coroutines.CoroutineScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.Dispatchers.IO + kotlinx.coroutines.SupervisorJob() +
            // Fire-and-forget DataStore writes land here (PinSecurityManager, the admin receiver).
            // `DataStore.edit` throws IOException on a full disk; without a handler that is an
            // uncaught coroutine exception, i.e. the launcher process dies because a setting
            // could not be saved. Log it and stay up.
            kotlinx.coroutines.CoroutineExceptionHandler { _, e ->
                android.util.Log.e(TAG, "Uncaught error in background work; the launcher stays up", e)
            }
    )

    lateinit var crashLoopGuard: org.calmaphone.app.core.system.CrashLoopGuard
        private set

    var isSafeMode: Boolean = false
        private set

    @androidx.annotation.VisibleForTesting
    fun setSafeModeForTesting(safeMode: Boolean) {
        this.isSafeMode = safeMode
    }

    @androidx.annotation.VisibleForTesting
    fun setCrashLoopGuardForTesting(guard: org.calmaphone.app.core.system.CrashLoopGuard) {
        this.crashLoopGuard = guard
        this.isSafeMode = guard.isSafeModeActive()
    }

    @androidx.annotation.VisibleForTesting
    val isPackageChangeReceiverRegistered: Boolean
        get() = packageChangeReceiver != null

    override fun onCreate() {
        super.onCreate()
        instance = this

        if (!::crashLoopGuard.isInitialized) {
            val currentVersion = try {
                packageManager.getPackageInfo(packageName, 0).let {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                        it.longVersionCode
                    } else {
                        @Suppress("DEPRECATION") it.versionCode.toLong()
                    }
                }
            } catch (e: Exception) {
                1L
            }
            val guard = org.calmaphone.app.core.system.CrashLoopGuard(
                storageDir = org.calmaphone.app.core.system.CrashLoopGuard.resolveStorageDir(this),
                currentVersionCode = currentVersion
            ).also {
                it.installHandler()
            }
            this.crashLoopGuard = guard
            this.isSafeMode = guard.isSafeModeActive()
        }

        if (isSafeMode) {
            android.util.Log.w(TAG, "SAFE MODE ENGAGED: repeated crashes detected in last 10 minutes")
        }

        org.calmaphone.app.core.policy.features.health.ICalmaWaHealthProbe.provider = { ctx ->
            org.calmaphone.app.features.calmawa.health.CalmaWaHealthProbe.getInstance(ctx)
        }

        container = DefaultAppContainer(this, appScope)

        org.calmaphone.app.core.designsystem.SeniorSoundPlayer.init(this)

        appScope.launch {
            container.pinSecurityManager.isButtonClickSoundEnabled.collect { enabled ->
                org.calmaphone.app.core.designsystem.SeniorSoundPlayer.isEnabled = enabled
            }
        }

        appScope.launch {
            kotlinx.coroutines.flow.combine(callStateFlow, container.telephonyCallManager.nativeCallActive) { callState, nativeActive ->
                callState != null || nativeActive
            }.collect { active ->
                org.calmaphone.app.core.designsystem.SeniorSoundPlayer.isCallActive = active
            }
        }

        if (!android.os.Build.FINGERPRINT.contains("robolectric", ignoreCase = true)) {
            mainScope.launch {
                kotlinx.coroutines.delay(org.calmaphone.app.core.system.CrashLoopGuard.RESET_UPTIME_MS)
                crashLoopGuard.resetCrashCounter()
                android.util.Log.i(TAG, "5-minute uptime reached: crash counter reset")
            }

            // FAST BOOT (1): deferred listener registrations on the MAIN THREAD.
            // Cannot run on background thread: PhoneStateListener (API < 31) and system listeners
            // require a Looper. Launched on Main coroutine with a small delay so onCreate returns
            // immediately and the first frame renders faster.
            mainScope.launch {
                kotlinx.coroutines.delay(150)
                ensureCoreServicesRunning()
            }
        }

        // FAST BOOT (2): DPM policies are safe off the main thread (do not require Looper)
        // and represent the slowest IPC calls during startup.
        startupScope.launch {
            if (!isSafeMode) {
                applyDeviceOwnerPoliciesIfNeeded()
                // T-308: only after the startup apply/repair, so the sync's first value -- the
                // stored lock type -- is the last word on the keyguard. In appScope for its
                // exception handler: the collector lives as long as the process.
                startKeyguardPolicySync()
            } else {
                if (container.devicePolicyController.isDeviceOwner()) {
                    container.devicePolicyController.liftSafeBootRestriction()
                }
                // T-318: the padlock is not shown in safe mode, so Android's keyguard must be back.
                applySafeModeKeyguard()
            }
        }

        // FAST BOOT (3) / C-06: build the feature catalog off the main thread, during the intro
        // splash. Constructing it parses assets/features_config.json and then walks every
        // feature's required permissions, each one a real binder round trip (checkSelfPermission,
        // RoleManager, NotificationManager, Settings.Secure, getDefaultSmsPackage). Its lazy was
        // first touched inside the Home launcher's first composition, so all of that landed on the
        // very first frame.
        //
        // Nothing here needs a Looper. `by lazy` is SYNCHRONIZED, so if the UI arrives first it
        // blocks briefly rather than building it twice; in practice it is warm before the splash
        // clears.
        if (!isSafeMode) {
            startupScope.launch {
                runSuspendCatchingNonCancellation(TAG, "Feature catalog warm-up failed") {
                    container.featureStateManager
                }
            }
        }
    }

    /**
     * Starts long-running core background services once per process.
     *
     * Idempotent: called during normal startup and also from system events
     * ([org.calmaphone.app.core.system.SystemEventsReceiver]: reboot and APK update).
     *
     * Must be invoked on the main thread: `PhoneStateListener` (API < 31) requires a Looper.
     */
    fun ensureCoreServicesRunning() {
        if (coreServicesStarted) {
            // Cheap, idempotent retry of the one start that can fail legitimately: registering the
            // telephony listener throws SecurityException until READ_PHONE_STATE is granted in the
            // setup wizard, and nothing else re-attempted it in that process, so the native-call
            // signal stayed dark until the next restart. MainActivity.onResume calls back here.
            runCatching { container.telephonyCallManager.startListening() }
                .onFailure { android.util.Log.e(TAG, "Could not start telephony monitoring", it) }
            // Retry cellular coverage listener registration on app resume if previous attempt failed
            runCatching { container.networkStatusHelper.retryTelephonyListenerOnResume() }
                .onFailure { android.util.Log.e(TAG, "Could not retry network listener on resume", it) }
            return
        }
        coreServicesStarted = true

        if (isSafeMode) {
            android.util.Log.w(TAG, "Safe mode active: skipping non-essential subsystems and preloads")
            if (!android.os.Build.FINGERPRINT.contains("robolectric", ignoreCase = true)) {
                runCatching { container.volumeLockManager.startEnforcement() }
                    .onFailure { android.util.Log.e(TAG, "Could not start volume enforcement", it) }
            }
            runCatching { container.telephonyCallManager.startListening() }
                .onFailure { android.util.Log.e(TAG, "Could not start telephony monitoring", it) }
            runCatching { container.networkStatusHelper.startMonitoring() }
                .onFailure { android.util.Log.e(TAG, "Could not start network monitoring", it) }
            return
        }

        // C-18: each service starts on its own. This was one try/catch around all of them, so the
        // first throw skipped every later start -- silently, leaving the phone with no telephony or
        // network monitoring -- and then reset the guard flag, so a later pass re-ran the ones that
        // had already succeeded. All four are idempotent now, so the flag stays true.
        if (!android.os.Build.FINGERPRINT.contains("robolectric", ignoreCase = true)) {
            runCatching { container.volumeLockManager.startEnforcement() }
                .onFailure { android.util.Log.e(TAG, "Could not start volume enforcement", it) }
        }
        if (container.devicePolicyController.isDeviceOwner()) {
            runCatching { container.wakeSensorService.startListening() }
                .onFailure { android.util.Log.e(TAG, "Could not start wake sensors", it) }
        } else {
            android.util.Log.i(TAG, "WakeSensorService skipped: device is not in Device Owner mode")
        }
        runCatching { container.telephonyCallManager.startListening() }
            .onFailure { android.util.Log.e(TAG, "Could not start telephony monitoring", it) }
        runCatching { container.networkStatusHelper.startMonitoring() }
            .onFailure { android.util.Log.e(TAG, "Could not start network monitoring", it) }
        runCatching { registerPackageChangeReceiver() }
            .onFailure { android.util.Log.e(TAG, "Could not observe package changes", it) }

        try {
            container.installedAppsRepository.preloadAsync()
            // SMS inbox preload: opens instantly when tapped. Only where the distribution ships
            // the SMS app (the Play build declares no SMS permission at all).
            if (org.calmaphone.app.core.policy.Distribution.SMS_FEATURE_SUPPORTED) {
                container.smsRepository.preloadAsync()
            }
            // Contacts preload: Phone app opens with contacts in cache. The observer keeps that
            // cache honest, so the preload is not undone by a short TTL before it is ever used.
            container.contactsRepository.startObservingChanges()
            startupScope.launch {
                catchSuspendNonCancellation(TAG, "Contacts pre-warm skipped") {
                    container.contactsRepository.getContacts()
                }
            }
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Error warming up caches", e)
        }
    }

    /**
     * Keeps the installed-apps cache honest.
     *
     * L-09: the repository scanned the PackageManager once per process and never looked again, so
     * an app installed or updated afterwards never appeared in the drawer, and an uninstalled one
     * kept its tile on Home -- where tapping it launches nothing and still drops lock task through
     * KioskGate. Package broadcasts are implicit and cannot be declared in the manifest since
     * Android 8, so the receiver is registered at runtime for the life of the process.
     */
    private var packageChangeReceiver: android.content.BroadcastReceiver? = null

    private fun registerPackageChangeReceiver() {
        if (packageChangeReceiver != null) return
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
                android.util.Log.i(TAG, "Package set changed (${intent?.action}); dropping the app cache")
                container.installedAppsRepository.invalidate()
            }
        }
        val filter = android.content.IntentFilter().apply {
            addAction(android.content.Intent.ACTION_PACKAGE_ADDED)
            addAction(android.content.Intent.ACTION_PACKAGE_REMOVED)
            addAction(android.content.Intent.ACTION_PACKAGE_REPLACED)
            addAction(android.content.Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        androidx.core.content.ContextCompat.registerReceiver(
            this,
            receiver,
            filter,
            androidx.core.content.ContextCompat.RECEIVER_EXPORTED
        )
        packageChangeReceiver = receiver
    }

    /**
     * Applies Device Owner policies ONLY if not already applied for this app version.
     * Prevents duplicate IPC overhead on boot since policies persist in the system.
     */
    private suspend fun applyDeviceOwnerPoliciesIfNeeded() {
        try {
            if (!container.devicePolicyController.isDeviceOwner()) return

            // T-308: both paths below apply the keyguard policy from a synchronous read of the
            // lock type (SettingsStore.now). Read it once through DataStore first, so that read is
            // served from the real snapshot and never from the default of a store still loading.
            container.settingsStore.read(org.calmaphone.app.core.settings.SettingsCatalog.LOCKSCREEN_ENABLED)

            val currentVersion = catchNonCancellation {
                packageManager.getPackageInfo(packageName, 0).let {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                        it.longVersionCode.toInt()
                    } else {
                        @Suppress("DEPRECATION") it.versionCode
                    }
                }
            } ?: -1

            val appliedVersion = container.pinSecurityManager.appliedPoliciesVersion.first()
            if (appliedVersion == currentVersion && currentVersion > 0) {
                // C-35: the stamp is a fast path, not a one-shot latch. Before trusting it, read
                // back the two invariants Android lets us verify and repair whatever drifted --
                // two binder reads, off the main thread. Without this, one transient DPM rejection
                // on first boot left the device permanently half-provisioned (visible status bar,
                // keyguard on, DISALLOW_FACTORY_RESET missing, or not the persistent HOME) with no
                // retry until the APK version changed and no signal to the caregiver.
                val drifted = container.devicePolicyController.verifyAndRepairPolicies()
                if (drifted.isEmpty()) {
                    android.util.Log.d(TAG, "Device Owner policies already applied for version $currentVersion; skipping")
                } else {
                    android.util.Log.w(TAG, "Device Owner policies had drifted, re-applied: $drifted")
                }
                return
            }

            val failures = container.devicePolicyController.applyInitialProvisioningPolicies()
            if (currentVersion > 0 && failures.isEmpty()) {
                container.pinSecurityManager.setAppliedPoliciesVersion(currentVersion)
            } else if (failures.isNotEmpty()) {
                android.util.Log.w(TAG, "Some initial Device Owner policies failed: $failures; will retry on next startup")
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Failure during provisioning must not crash the process or abort OOBE
            android.util.Log.e(TAG, "Error applying initial Device Owner policies", e)
        }
    }

    /**
     * T-308: keeps Android's keyguard in step with the caregiver's lock type (padlock or Android's
     * lock) for every later change of the setting. Device Owner is checked per change inside.
     */
    private fun startKeyguardPolicySync() {
        catchNonCancellation(TAG, "Could not start the keyguard policy sync") {
            org.calmaphone.app.core.admin.KeyguardPolicySync(
                devicePolicyController = container.devicePolicyController,
                padlockEnabled = container.settingsStore.flow(
                    org.calmaphone.app.core.settings.SettingsCatalog.LOCKSCREEN_ENABLED
                )
            ).start(appScope)
        }
    }

    /** T-318: safe mode on a Device Owner phone re-enables Android's keyguard (guarded, logged). */
    private fun applySafeModeKeyguard() {
        catchNonCancellation(TAG, "Could not apply the safe-mode keyguard policy") {
            org.calmaphone.app.core.admin.KeyguardPolicySync(
                devicePolicyController = container.devicePolicyController,
                padlockEnabled = container.settingsStore.flow(
                    org.calmaphone.app.core.settings.SettingsCatalog.LOCKSCREEN_ENABLED
                )
            ).applySafeMode()
        }
    }

    fun triggerIncomingMessageAlert(alert: IncomingMessageAlert) {
        // Sound and vibration alert using configured notification tone
        try {
            container.ringtonePlayer.playNotificationTone()
        } catch (e: Exception) {
            android.util.Log.e("CalmaLauncherApp", "Error playing notification tone", e)
        }
        _pendingIncomingMessage.value = alert
        readAloudIfEnabled(alert)
    }

    /**
     * B-13: "Read messages aloud automatically" (TTS_AUTO_READ). Its only reader was the incoming
     * message dialog, removed from MainActivity in 4cffbb0, so the switch did nothing. Never during
     * a call, a temporary silence or with the ringer off: the senior asked for quiet there.
     *
     * T-302: with [Distribution.TTS_ENABLED] off this returns before anything else, so a stored or
     * remotely imported `tts_auto_read=true` can neither speak nor make the container build the
     * text-to-speech manager.
     */
    private fun readAloudIfEnabled(alert: IncomingMessageAlert) {
        if (!Distribution.TTS_ENABLED) return
        appScope.launch {
            runSuspendCatchingNonCancellation("CalmaLauncherApp", "Could not read the message aloud") {
                if (!container.settingsStore.now(org.calmaphone.app.core.settings.SettingsCatalog.TTS_AUTO_READ)) return@runSuspendCatchingNonCancellation
                if (callStateFlow.value != null || nativeCallActive.value) return@runSuspendCatchingNonCancellation
                if (container.volumeLockManager.isTemporarySilenceActive()) return@runSuspendCatchingNonCancellation
                val audio = getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager
                if (audio != null && audio.ringerMode != android.media.AudioManager.RINGER_MODE_NORMAL) return@runSuspendCatchingNonCancellation
                // Let the notification tone finish first.
                kotlinx.coroutines.delay(1_500L)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    container.ttsManager.speakAlert(alert.senderName, alert.messageBody)
                }
            }
        }
    }

    /**
     * Publishes call state through container's [TelephonyCallManager] (C-21, C-28).
     */
    @JvmOverloads
    fun updateCallState(
        state: ActiveCallState?,
        source: CallStateArbiter.Source = CallStateArbiter.Source.RECEIVER
    ) {
        container.telephonyCallManager.updateCallState(state, source)
    }

    /** Whether the radio has a call, even one whose UI belongs to another dialer (C-28). */
    val nativeCallActive: StateFlow<Boolean> get() = container.telephonyCallManager.nativeCallActive

    fun reResolveCatalogStrings(context: android.content.Context) {
        if (::container.isInitialized) {
            container.featureStateManager.reResolveCatalogStrings(context)
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        reResolveCatalogStrings(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        container.installedAppsRepository.onTrimMemory(level)
    }

    override fun onTerminate() {
        super.onTerminate()
        packageChangeReceiver?.let { runCatching { unregisterReceiver(it) } }
        packageChangeReceiver = null
        // T-302: only shut the manager down when it can exist; do not build it just to stop it.
        if (Distribution.TTS_ENABLED) container.ttsManager.shutdown()
        container.volumeLockManager.stopEnforcement()
        container.wakeSensorService.stopListening()
        container.telephonyCallManager.stopListening()
        container.networkStatusHelper.stopMonitoring()
        container.featureStateManager.close()
    }

    companion object {
        private const val TAG = "CalmaLauncherApp"

        lateinit var instance: CalmaLauncherApp
            private set
    }
}
