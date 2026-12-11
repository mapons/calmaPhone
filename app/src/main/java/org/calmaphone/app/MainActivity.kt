package org.calmaphone.app

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.features.navigation.RootRoute
import org.calmaphone.app.features.navigation.decideRootRoute
import org.calmaphone.app.core.admin.KioskGate
import org.calmaphone.app.core.licensing.TrialExpiryWarning
import org.calmaphone.app.core.licensing.model.EntitlementState
import org.calmaphone.app.core.policy.Distribution
import org.calmaphone.app.core.policy.LockScreenPolicy
import org.calmaphone.app.core.policy.CallScreenPolicy
import org.calmaphone.app.core.policy.ExternalDestinations
import org.calmaphone.app.core.policy.SystemStateProbe
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.telephony.CallStateArbiter
import org.calmaphone.app.core.telephony.DialIntentParser
import org.calmaphone.app.core.theme.CalmaLauncherTheme
import org.calmaphone.app.features.call.ActiveCallScreen
import org.calmaphone.app.features.calmawa.audio.AudioRecorderHelper
import org.calmaphone.app.features.navigation.LauncherAppNavHost
import org.calmaphone.app.features.lockscreen.SeniorLockScreen
import org.calmaphone.app.core.util.runSuspendCatchingNonCancellation
import org.calmaphone.app.features.intro.CalmaIntroScreen
import org.calmaphone.app.features.wizard.SetupWizardScreen
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableLongStateOf

class MainActivity : ComponentActivity() {

    private val app by lazy { application as CalmaLauncherApp }
    private val container: org.calmaphone.app.core.di.AppContainer by lazy { app.container }

    private var lastUnlockTime: Long = System.currentTimeMillis()
    var isInternalLocked by mutableStateOf(false)
        internal set

    // Reapply immersive mode when turning screen on: avoids Android navigation bar
    // momentary glitch upon waking up on lock screen
    private val screenOnReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON -> {
                    try {
                        container.systemUiController.applyImmersiveMode(this@MainActivity)
                    } catch (e: Exception) {
                        Log.d("MainActivity", "Failed to apply immersive mode on screen on", e)
                    }
                }
                Intent.ACTION_USER_PRESENT -> {
                    isInternalLocked = false
                    updateLockScreenWindowFlags(anyCallInProgress())
                    lastUnlockTime = System.currentTimeMillis()

                    // When UNLOCKING with an ongoing call while we are the default dialer, MIUI
                    // sometimes pushes its system in-call UI ahead (system UI race condition).
                    // If our Activity does not regain the foreground it misses onResume.
                    // Here we bring it back to front: the best a non-system app can do.
                    if (app.callStateFlow.value != null &&
                        org.calmaphone.app.core.telephony.CalmaInCallService.isDefaultDialer(this@MainActivity)
                    ) {
                        try {
                            startActivity(
                                Intent(this@MainActivity, MainActivity::class.java).apply {
                                    flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP
                                }
                            )
                        } catch (e: Exception) {
                            Log.w("MainActivity", "Failed to reorder activity to front on user present", e)
                        }
                    }
                }
            }
        }
    }

    // First config flag cache (avoids duplicate dialogs on top of the setup wizard)
    private var isFirstConfigCompletedCache = false


    // Onboarding flag cache: screen is NOT pinned while wizard is open
    private var isOnboardingCompletedCache = false



    // Anti-storm guard for screen pinning re-arming (see reArmScreenPinningIfNeeded)
    private var lastPinningAttemptAt = 0L

    /**
     * M-03: kiosk containment lives in its own object now.
     *
     * The rules it holds decide whether the senior can leave the launcher, and they were buried in
     * the middle of a 1,300-line Activity that also carried four receivers, the window flags, the
     * navigation graph and the bottom bar.
     */
    private val kiosk by lazy {
        container.kioskCoordinator
    }
    @VisibleForTesting
    internal var currentScreenRoute = "home"
    /**
     * Caregiver-facing routes. Returning to one of these may re-arm screen pinning, which raises
     * Android's confirmation dialog -- acceptable in front of a caregiver, never in front of the
     * senior.
     *
     * K-09: "app_drawer" is the SENIOR's overflow drawer, reached from the Home grid, and it was
     * listed here. Coming back to it from an app therefore raised the system "pin this screen?"
     * prompt on a senior surface, which the comment in reArmScreenPinningIfNeeded explicitly
     * forbids. "admin_app_drawer" is the caregiver's toolbox inside admin and stays.
     */
    private val adminRoutes = setOf("admin_settings", "permissions", "sensor_test", "admin_app_drawer")

    /**
     * Requests to return to Home screen originating from outside Compose.
     *
     * Pressing Home while the app is in the foreground triggers [onNewIntent] without recreating
     * the Activity. Because navigation state lives in Compose NavHost, this bridge routes the
     * user back to the Home screen from SMS, Camera, or Dialer.
     */
    private val homeRequests = MutableSharedFlow<Long>(extraBufferCapacity = 1)

    /**
     * Phone number received from an external app: `tel:` URI links from Android contacts,
     * browser, SMS, PDF, or the hardware call key.
     *
     * Backed by `StateFlow` to reliably handle cold boot before NavHost subscribes.
     * `null` = no pending dial request; empty string = open dialer without pre-filled number.
     *
     * T-120 (SEC-01): untrusted. MainActivity is exported with BROWSABLE dial filters, so any app
     * or web page can put a string here. It is only ever a request: the navigation graph drops it
     * while the phone app is switched off, and DialerScreen sanitizes it and asks the senior before
     * anything is dialled. Nothing on this path may call CallHelper directly.
     */
    private val pendingDial = MutableStateFlow<String?>(null)
    private val pendingDestination = MutableStateFlow<String?>(null)

    /**
     * Setup wizard just finished.
     *
     * Opens Admin Settings directly upon completion, bypassing the senior lock screen and PIN
     * prompt since the caregiver is actively configuring the device.
     */
    private val openInitialSetupRequest = MutableStateFlow(false)

    companion object {
        // Prevents double-counting the same boot if the Activity is recreated within the same process
        private var processLaunchCounted = false

        /** A-09: recorded in REQUESTED_PERMISSIONS once the Device Owner dialer-role prompt was shown. */
        private const val DIALER_ROLE_REQUEST_MARK = "role_dialer_auto_request"

        /** RB-10 / A-09: Request default Phone app role once per boot in DO mode (persists across config change recreation). */
        @VisibleForTesting
        internal var hasRequestedDialerRole = false

        /** B-06: how long after starting an own activity a leave hint is still that launch. */
        private const val OWN_LAUNCH_WINDOW_MS = 2_000L

        /** T-138 / RB-10: Preserves internal lock state across Activity recreation. */
        private const val KEY_INTERNAL_LOCKED = "state_internal_locked"

        /**
         * MZ-03: posts, updates or cancels the caregiver's trial-expiry notification for [state].
         *
         * T-301: with Premium switched off there is no trial, so nothing is checked and the
         * notification manager is never touched. Returns whether the check ran.
         */
        @VisibleForTesting
        internal fun checkTrialExpiryOnResume(
            context: Context,
            state: EntitlementState,
            premiumEnabled: Boolean = Distribution.PREMIUM_ENABLED
        ): Boolean {
            if (!premiumEnabled) return false
            TrialExpiryWarning.checkAndNotify(context, state)
            return true
        }
    }

    private val windowFlagsController = org.calmaphone.app.core.system.LockScreenWindowFlagsController()
    private val hardwareKeyInterceptor by lazy {
        org.calmaphone.app.core.system.HardwareKeyInterceptor(
            isCallInProgress = { anyCallInProgress() }
        ) {
            container.volumeLockManager
        }
    }

    fun updateLockScreenWindowFlags(shouldShowOverLock: Boolean) {
        windowFlagsController.updateFlags(this, shouldShowOverLock)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // ANTI-BRICK SAFETY NET: if windowBackground (splash) fails to inflate due to a defective
        // resource, the Activity would crash before rendering and trap the device in a kiosk crash-loop.
        // On failure, fall back to a solid background so startup continues.
        try {
            window.setBackgroundDrawableResource(R.drawable.splash_background)
        } catch (e: Throwable) {
            Log.e("MainActivity", "Failed to inflate splash background; using fallback solid color", e)
            try {
                window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0xFF0D47A1.toInt()))
            } catch (e2: Throwable) {
                Log.w("MainActivity", "Failed to apply solid fallback background", e2)
            }
        }

        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            isInternalLocked = savedInstanceState.getBoolean(KEY_INTERNAL_LOCKED, false)
        }
        (application as? CalmaLauncherApp)?.reResolveCatalogStrings(this)

        // T-01: Back never leaves the launcher. Registered before setContent so that every
        // screen's BackHandler outranks it; see KioskBackContainment for why this replaced the
        // onBackPressed() override (predictive back, targetSdk 36).
        org.calmaphone.app.core.system.KioskBackContainment.install(this)

        // Disable screenshots and screen recording in release builds (Secure Mode)
        if (!BuildConfig.DEBUG) {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE
            )
        }

        updateLockScreenWindowFlags(true)

        // B-04: raise the show-when-locked flags as soon as a call appears, from a collector that
        // is NOT tied to STARTED. The Compose effect that manages these flags only runs while the
        // Activity is started, and behind a secure keyguard it never gets there: with the flags
        // already dropped to false, an incoming call rang while Answer stayed hidden until the
        // senior unlocked. Lowering the flags again is left to that effect.
        lifecycleScope.launch {
            app.callStateFlow.collect { state ->
                if (state != null) updateLockScreenWindowFlags(true)
            }
        }

        // Permissions are requested on-demand when the user clicks to activate a specific feature
        // in the setup wizard or settings screen, following the modular feature architecture.

        container.systemUiController.applyImmersiveMode(this)

        try {
            ContextCompat.registerReceiver(
                this,
                screenOnReceiver,
                IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(Intent.ACTION_USER_PRESENT)
                },
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        } catch (e: Exception) {
            Log.w("MainActivity", "Could not register SCREEN_ON receiver", e)
        }

        // Launch counter (once per process) + first config flag cache,
        // used by the First Configuration permission wizard
        lifecycleScope.launch {
            if (!processLaunchCounted) {
                processLaunchCounted = true
                runSuspendCatchingNonCancellation("MainActivity", "Could not increment launch counter") {
                    container.pinSecurityManager.incrementLaunchCount()
                }
            }
            container.pinSecurityManager.isFirstConfigCompleted.collect {
                isFirstConfigCompletedCache = it
            }
        }

        kiosk.observeSettings(
            scope = lifecycleScope,
            kioskEnabled = container.pinSecurityManager.isKioskEnabled,
            pinningEnabled = container.pinSecurityManager.isPinningEnabled,
            externalAppsEnabled = container.pinSecurityManager.isExternalAppsEnabled,
            activity = this,
            onPinningEnabledOnAdminRoute = { reArmScreenPinningIfNeeded() }
        )

        lifecycleScope.launch {
            container.pinSecurityManager.isOnboardingCompleted.collect { completed ->
                isOnboardingCompletedCache = completed
            }
        }

        // Brightness chosen by administrator. Without Device Owner, system brightness cannot be
        // altered directly (requires WRITE_SETTINGS), so it is applied to this window.
        // BRIGHTNESS_OVERRIDE_NONE returns control to system auto-brightness.
        lifecycleScope.launch {
            container.pinSecurityManager.isAutoBrightness
                .combine(container.pinSecurityManager.screenBrightnessLevel) { auto, level ->
                    if (auto) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE else level.coerceIn(0.15f, 1f)
                }
                .collect { brightness ->
                    window.attributes = window.attributes.apply { screenBrightness = brightness }
                }
        }

        // Cold boot via tel: URI link or destination trigger
        handleDialIntent(intent)
        handleNavigationIntent(intent)

        setContent {
            // Light/Dark theme configured by administrator (defaults to light). The initial value
            // is the stored one when DataStore has already loaded, so a cold start does not flash
            // the other palette.
            val isDarkTheme by container.pinSecurityManager.isDarkTheme.collectAsStateWithLifecycle(
                initialValue = remember { container.settingsStore.now(SettingsCatalog.DARK_THEME) }
            )

            CalmaLauncherTheme(darkTheme = isDarkTheme) {
                val bannerHostState = remember {
                    org.calmaphone.app.core.designsystem.SeniorBannerHostState(
                        // T-302: with TTS off the manager is not even requested from the container.
                        ttsManager = if (org.calmaphone.app.core.policy.Distribution.TTS_ENABLED) container.ttsManager else null,
                        isTtsEnabled = {
                            org.calmaphone.app.core.policy.Distribution.TTS_ENABLED &&
                                container.settingsStore.now(org.calmaphone.app.core.settings.SettingsCatalog.TTS_AUTO_READ)
                        }
                    )
                }

                androidx.compose.runtime.CompositionLocalProvider(
                    org.calmaphone.app.core.di.LocalAppContainer provides container,
                    org.calmaphone.app.core.designsystem.LocalSeniorBannerHost provides bannerHostState
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = AppBackground
                    ) {
                    val scope = rememberCoroutineScope()
                    // K-07: re-read on every resume, not once per composition. C-23 made the
                    // containment controller consult the DPM live because Device Owner can be
                    // revoked in-process (clearDeviceOwnerAndResetLauncher does not restart the
                    // app); the UI that decides which branch to render was still frozen at first
                    // composition, so after that flow the launcher kept rendering the Device Owner
                    // world -- no setup wizard, no pinning card -- until the process died.
                    var isDeviceOwner by remember { mutableStateOf(container.devicePolicyController.isDeviceOwner()) }
                    DisposableEffect(Unit) {
                        val observer = LifecycleEventObserver { _, event ->
                            if (event == Lifecycle.Event.ON_RESUME) {
                                isDeviceOwner = container.devicePolicyController.isDeviceOwner()
                            }
                        }
                        lifecycle.addObserver(observer)
                        onDispose { lifecycle.removeObserver(observer) }
                    }
                    // Tri-state intentionally: null = loading state (DataStore has not emitted yet).
                    // Avoids flashing the setup wizard during cold boot.
                    val onboardingCompleted: Boolean? by produceState<Boolean?>(
                        initialValue = if (isDeviceOwner) true else null
                    ) {
                        container.pinSecurityManager.isOnboardingCompleted.collect { value = it }
                    }
                    val isOnboardingCompleted = onboardingCompleted == true
                    val initialLockscreenPref = remember {
                        container.settingsStore.now(org.calmaphone.app.core.settings.SettingsCatalog.LOCKSCREEN_ENABLED)
                    }
                    val lockscreenPreference by container.pinSecurityManager.isLockscreenEnabled.collectAsStateWithLifecycle(initialValue = initialLockscreenPref)
                    var hasAndroidLock by remember { mutableStateOf(SystemStateProbe.hasSystemLockScreen(this@MainActivity)) }
                    DisposableEffect(Unit) {
                        val observer = LifecycleEventObserver { _, event ->
                            if (event == Lifecycle.Event.ON_RESUME) {
                                hasAndroidLock = SystemStateProbe.hasSystemLockScreen(this@MainActivity)
                            }
                        }
                        lifecycle.addObserver(observer)
                        onDispose { lifecycle.removeObserver(observer) }
                    }
                    val isLockscreenEnabled = LockScreenPolicy.evaluate(
                        isDeviceOwner = isDeviceOwner,
                        hasAndroidLock = hasAndroidLock,
                        preference = lockscreenPreference
                    ).isActive
                    val activeCallState by app.callStateFlow.collectAsStateWithLifecycle()
                    val userCanToggleHandsfree by container.pinSecurityManager.userCanToggleHandsfree.collectAsStateWithLifecycle(initialValue = false)
                    val antiScamWarningEnabled by container.pinSecurityManager.antiScamWarningEnabled.collectAsStateWithLifecycle(initialValue = true)
                    val secretFamilyWord by container.pinSecurityManager.secretFamilyWord.collectAsStateWithLifecycle(initialValue = "")

                    // First Configuration Wizard (permissions)
                    val isFirstConfigCompleted by container.pinSecurityManager.isFirstConfigCompleted.collectAsStateWithLifecycle(initialValue = true)
                    // A-02: provisioned kiosks only, on the first boot after provisioning, when the
                    // installer is holding the phone. On a non-Device-Owner phone it used to take
                    // over Home from the second launch on (a reboot, an update, a killed process),
                    // with no PIN, in front of the senior -- who could press DISABLE on a feature
                    // there. Those phones already went through permissions in the setup wizard,
                    // and the admin health banner reports anything still missing.
                    val firstConfigDue = !isFirstConfigCompleted && isDeviceOwner
                    // L-10: the six system probes run per resume, not per recomposition.
                    //
                    // `isFirstConfigNeeded` asks the package manager, the telecom manager, the
                    // notification policy service and the device policy manager whether setup is
                    // still outstanding. It was called straight from the composition body, so
                    // every recomposition of the root -- a clock tick, a battery change, a call
                    // arriving -- re-ran all six across binder calls, on the main thread, on the
                    // launcher's own root. None of those answers can change while the Activity is
                    // resumed anyway: granting a permission means leaving the app and coming back,
                    // which is exactly ON_RESUME.
                    var firstConfigNeeded by remember {
                        mutableStateOf(
                            org.calmaphone.app.features.wizard.isFirstConfigNeeded(
                                this@MainActivity,
                                isDeviceOwner
                            )
                        )
                    }
                    DisposableEffect(isDeviceOwner) {
                        firstConfigNeeded = org.calmaphone.app.features.wizard.isFirstConfigNeeded(
                            this@MainActivity,
                            isDeviceOwner
                        )
                        val observer = LifecycleEventObserver { _, event ->
                            if (event == Lifecycle.Event.ON_RESUME) {
                                firstConfigNeeded =
                                    org.calmaphone.app.features.wizard.isFirstConfigNeeded(
                                        this@MainActivity,
                                        isDeviceOwner
                                    )
                            }
                        }
                        lifecycle.addObserver(observer)
                        onDispose { lifecycle.removeObserver(observer) }
                    }

                    LaunchedEffect(isFirstConfigCompleted, firstConfigNeeded) {
                        if (!isFirstConfigCompleted && !firstConfigNeeded) {
                            // RB-06: this runs at startup on a provisioned kiosk, so an exception
                            // here is a Device Owner boot loop. SettingsStore already absorbs the
                            // IOException of a full disk (and tells the caregiver); anything else
                            // is logged too, and the write is simply retried on the next start.
                            runSuspendCatchingNonCancellation("MainActivity", "Could not record first configuration as completed") {
                                container.pinSecurityManager.setFirstConfigCompleted(true)
                            }
                        }
                    }
                    val showFirstConfigWizard = firstConfigDue && firstConfigNeeded

                    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
                    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                    val safeTopPadding = maxOf(cutoutTop, statusBarTop, 28.dp)
                    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

                    // K-06: SCREEN_OFF only, on the main thread.
                    //
                    // This receiver also handled ACTION_USER_PRESENT, duplicating screenOnReceiver
                    // above, and it ran on a HandlerThread -- so its USER_PRESENT branch called
                    // updateLockScreenWindowFlags, i.e. setShowWhenLocked / window.addFlags, from
                    // a background thread. Window state is main-thread-only.
                    //
                    // Unlocking is screenOnReceiver's job; this one exists purely to raise the
                    // internal lock when the screen goes off, which is a single Compose state
                    // write and does not need a thread of its own.
                    DisposableEffect(isLockscreenEnabled) {
                        val screenOffReceiver = object : BroadcastReceiver() {
                            override fun onReceive(c: Context?, intent: Intent?) {
                                if (intent?.action == Intent.ACTION_SCREEN_OFF && isLockscreenEnabled) {
                                    isInternalLocked = true
                                }
                            }
                        }
                        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
                        ContextCompat.registerReceiver(
                            this@MainActivity,
                            screenOffReceiver,
                            filter,
                            ContextCompat.RECEIVER_NOT_EXPORTED
                        )
                        onDispose {
                            try {
                                unregisterReceiver(screenOffReceiver)
                            } catch (e: Exception) {
                                Log.d("MainActivity", "screenOffReceiver already unregistered", e)
                            }
                        }
                    }

                    LaunchedEffect(isLockscreenEnabled) {
                        if (!isLockscreenEnabled) {
                            isInternalLocked = false
                        }
                    }

                    LaunchedEffect(isLockscreenEnabled, isInternalLocked, activeCallState) {
                        val shouldShowOverLock = (isInternalLocked && isLockscreenEnabled) || activeCallState != null
                        updateLockScreenWindowFlags(shouldShowOverLock)
                    }

                    // Cold start initialization (T-138 / RB-10: only on cold boot, not on configuration change recreation)
                    LaunchedEffect(Unit) {
                        if (savedInstanceState == null) {
                            val enabledAtStart = LockScreenPolicy.evaluate(
                                isDeviceOwner = isDeviceOwner,
                                hasAndroidLock = SystemStateProbe.hasSystemLockScreen(this@MainActivity),
                                preference = container.pinSecurityManager.isLockscreenEnabled.first()
                            ).isActive
                            if (enabledAtStart) {
                                val isSecure = SystemStateProbe.hasSystemLockScreen(this@MainActivity)
                                val isKeyguardLocked = container.keyguardController.isKeyguardLocked
                                if (!isSecure || isKeyguardLocked) {
                                    isInternalLocked = true
                                }
                            }
                        }
                    }

                    // L-08: the splash covers settings not having loaded yet, and nothing else.
                    //
                    // There used to be a second, unconditional branch after this one that showed
                    // 1.8 s of branding on EVERY cold start once everything was already loaded.
                    // The launcher is not an app someone opens to see who made it -- it is what
                    // the phone looks like -- so that was 1.8 s of the phone appearing not to
                    // respond, several times a day, forever. It also did double duty by clearing
                    // this flag, which is now done explicitly below.
                    var showColdStartSplash by rememberSaveable { mutableStateOf(savedInstanceState == null) }

                    LaunchedEffect(onboardingCompleted) {
                        if (onboardingCompleted != null) showColdStartSplash = false
                    }

                    // T-170 / B-08: Hoist NavController to MainActivity scope so navigation state
                    // and HomeViewModel survive call cycles and lock screen transitions.
                    val navController = rememberNavController()

                    val rootRoute = decideRootRoute(
                        hasActiveCall = activeCallState != null,
                        isDefaultDialer = org.calmaphone.app.core.telephony.CalmaInCallService.isDefaultDialer(this),
                        showColdStartSplash = showColdStartSplash,
                        onboardingCompleted = onboardingCompleted,
                        isDeviceOwner = isDeviceOwner,
                        isSafeMode = app.isSafeMode,
                        isInternalLocked = isInternalLocked,
                        isLockscreenEnabled = isLockscreenEnabled,
                        showFirstConfigWizard = showFirstConfigWizard
                    )

                    // Compose LauncherAppNavHost once setup flow is done (or in DO / safe mode),
                    // keeping it continuously composed beneath Call and SeniorLock overlays.
                    val isSetupFlow = (!isDeviceOwner && !isOnboardingCompleted && !app.isSafeMode) ||
                            (showColdStartSplash && onboardingCompleted == null) ||
                            (showFirstConfigWizard && !app.isSafeMode)
                    val shouldComposeNavHost = !isSetupFlow

                    // T-214 (P-16): the call and lock overlays sit on top of the still-composed Home.
                    // They paint the whole screen (system-bar strips included, where Home's clock used
                    // to show through cut in half), and Home leaves the accessibility tree meanwhile so
                    // TalkBack cannot reach its tiles behind the call screen.
                    val overlayShown = rootRoute == RootRoute.Call || rootRoute == RootRoute.SeniorLock
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (shouldComposeNavHost) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(if (overlayShown) Modifier.clearAndSetSemantics {} else Modifier)
                            ) {
                                LauncherAppNavHost(
                                    navController = navController,
                                    homeRequests = homeRequests,
                                    pendingDial = pendingDial,
                                    onDialHandled = { pendingDial.value = null },
                                    pendingDestination = pendingDestination,
                                    onDestinationHandled = { pendingDestination.value = null },
                                    openInitialSetup = openInitialSetupRequest,
                                    onInitialSetupHandled = { openInitialSetupRequest.value = false },
                                    onCurrentRouteChanged = { route ->
                                        kiosk.onRouteChanged(isAdminRoute = route in adminRoutes, isHomeRoute = route == "home")
                                        currentScreenRoute = route
                                    }
                                )
                            }
                        }

                        when (rootRoute) {
                            RootRoute.Call -> {
                                // 1. Maximum Priority: Active or Incoming Call Screen (only when default dialer and feature active)
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(AppBackground)
                                        .pointerInput(Unit) {}
                                        .padding(top = safeTopPadding, bottom = navBarBottom)
                                ) {
                                    ActiveCallScreen(
                                        callState = activeCallState!!,
                                        userCanToggleHandsfree = userCanToggleHandsfree,
                                        antiScamWarningEnabled = antiScamWarningEnabled,
                                        secretFamilyWord = secretFamilyWord,
                                        onAnswerCall = {
                                            org.calmaphone.app.core.telephony.CalmaInCallService.answerCall(this@MainActivity)
                                        },
                                        onHangupCall = {
                                            org.calmaphone.app.core.telephony.CalmaInCallService.hangupCall(this@MainActivity)
                                            app.updateCallState(null, CallStateArbiter.Source.USER)
                                        },
                                        onRetryCall = { number ->
                                            app.updateCallState(null, CallStateArbiter.Source.USER)
                                            org.calmaphone.app.core.telephony.CallHelper.placeCall(this@MainActivity, number)
                                        }
                                    )
                                }
                            }
                            RootRoute.ColdStartSplash -> {
                                // Cold-boot DataStore loading: show the intro rather than a blank screen.
                                CalmaIntroScreen(
                                    onProceed = { showColdStartSplash = false },
                                    autoDismissMillis = 4000L
                                )
                            }
                            RootRoute.SetupWizard -> {
                                // 2. Initial Setup Wizard (Non-Device Owner / Play Store)
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .pointerInput(Unit) {}
                                        .padding(top = safeTopPadding, bottom = navBarBottom)
                                ) {
                                    SetupWizardScreen(
                                        onSetupComplete = {
                                            isInternalLocked = false
                                            openInitialSetupRequest.value = true
                                            scope.launch {
                                                container.pinSecurityManager.setOnboardingCompleted(true)
                                                // T-214: a later onboarding (factory state restored) starts at the intro.
                                                container.settingsStore.set(SettingsCatalog.SETUP_WIZARD_STEP, null)
                                                org.calmaphone.app.core.data.startPendingActivityFromNow(container.settingsStore)
                                                if (!org.calmaphone.app.features.wizard.isFirstConfigNeeded(this@MainActivity, isDeviceOwner)) {
                                                    container.pinSecurityManager.setFirstConfigCompleted(true)
                                                }
                                            }
                                        },
                                        onCancelSetup = {
                                            finish()
                                        }
                                    )
                                }
                            }
                            RootRoute.SeniorLock -> {
                                // 3. Senior 3D Lock Screen (Device Owner only, T-308). Android
                                // refuses to disable a secure keyguard, so with a PIN, pattern or
                                // fingerprint the padlock hands over to Android's own lock.
                                val hasSecureLock = hasAndroidLock
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(AppBackground)
                                        .pointerInput(Unit) {}
                                        .padding(top = safeTopPadding, bottom = navBarBottom)
                                ) {
                                    SeniorLockScreen(
                                        hasSecureLock = hasSecureLock,
                                        onUnlock = {
                                            container.keyguardController.requestDismissKeyguard(
                                                activity = this@MainActivity,
                                                onDismissSucceeded = {
                                                    isInternalLocked = false
                                                    lastUnlockTime = System.currentTimeMillis()
                                                    updateLockScreenWindowFlags(activeCallState != null)
                                                },
                                                onDismissCancelled = {
                                                    Log.d("MainActivity", "Keyguard dismiss cancelled by user")
                                                }
                                            )
                                        }
                                    )
                                }
                            }
                            RootRoute.FirstConfigWizard -> {
                                // 4. First Configuration permission wizard (Device Owner only: 1st boot after provisioning)
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .pointerInput(Unit) {}
                                        .padding(top = safeTopPadding, bottom = navBarBottom)
                                ) {
                                    org.calmaphone.app.features.wizard.FirstConfigWizardScreen(
                                        isDeviceOwner = isDeviceOwner,
                                        onFinish = {
                                            scope.launch {
                                                container.pinSecurityManager.setFirstConfigCompleted(true)
                                                org.calmaphone.app.core.data.startPendingActivityFromNow(container.settingsStore)
                                            }
                                        }
                                    )
                                }
                            }
                            RootRoute.MainNavHost -> {
                                // MainNavHost is rendered in the base layer of the Box
                            }
                        }

                        // Mount SeniorBannerHost on senior routes (S-17, T-204)
                        // Banners over the call screen must not cover the hang-up button
                        if (rootRoute != RootRoute.Call) {
                            org.calmaphone.app.core.designsystem.SeniorBannerHost(
                                state = bannerHostState,
                                modifier = Modifier.fillMaxSize(),
                                topPadding = safeTopPadding,
                                bottomPadding = navBarBottom
                            )
                        }
                    }

                    }
                }
            }
        }
    }

    /**
     * Home button pressed while Calma Launcher is already in the foreground.
     *
     * Android re-delivers the MAIN + CATEGORY_HOME intent here instead of recreating the Activity
     * (`launchMode="singleTask"`), making this the entry point to detect return-to-home requests.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)

        val isHomeRequest = intent.action == Intent.ACTION_MAIN &&
            intent.categories?.contains(Intent.CATEGORY_HOME) == true
        if (isHomeRequest) {
            homeRequests.tryEmit(SystemClock.elapsedRealtime())
        }

        handleDialIntent(intent)
        handleNavigationIntent(intent)
    }

    /**
     * Dispatches the phone number from a dial intent so NavHost navigates to the dialer.
     * The intent is subsequently neutralized to prevent re-triggering upon recreation.
     *
     * T-120: this is a request to OPEN the dialer with a number, never to call it -- the same
     * contract ACTION_DIAL has everywhere on Android. See [pendingDial].
     */
    private fun handleDialIntent(intent: Intent?) {
        val dialNumber = DialIntentParser.numberFrom(intent) ?: return
        pendingDial.value = dialNumber
        setIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
    }

    /**
     * Dispatches the OPEN_DESTINATION extra so NavHost navigates to that screen.
     *
     * MainActivity is exported because it is the HOME activity, so ANY app on the device can start
     * it with arbitrary extras. The destination is therefore matched against a closed allow-list of
     * screens that are safe to reach without authentication; anything else -- an admin route, or a
     * route that does not exist and would make navigate() throw inside a LaunchedEffect, bricking
     * the launcher on every resume -- is dropped. The extra is always consumed, so a rejected value
     * cannot be replayed on the next Activity recreation.
     *
     * T-120 (SEC-11): an allowed route still has to have its feature switched on; the navigation
     * graph checks that when it opens the route, against the settings of that moment, and lands on
     * Home otherwise.
     */
    private fun handleNavigationIntent(intent: Intent?) {
        val dest = intent?.getStringExtra("OPEN_DESTINATION")
        intent?.removeExtra("OPEN_DESTINATION")
        if (dest.isNullOrBlank()) return
        val allowed = ExternalDestinations.resolve(dest)
        if (allowed == null) {
            Log.w("MainActivity", "Rejected OPEN_DESTINATION from an external intent: $dest")
            return
        }
        pendingDestination.value = allowed
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
    }

    /**
     * Whether ANY call is in progress -- ours, or one whose UI belongs to the manufacturer's dialer.
     *
     * C-28: TelephonyCallManager used to publish into callStateFlow, and the kiosk recovery guards
     * read that flow to know when to stand down. Turning it into a pure observer would have made
     * those guards fight the system in-call UI whenever we are not the default dialer -- pulling a
     * senior off a live call. They read the radio signal instead.
     */
    private fun anyCallInProgress(): Boolean =
        container.telephonyCallManager.callStateFlow.value != null || container.telephonyCallManager.nativeCallActive.value

    override fun onResume() {
        super.onResume()
        val app = application as CalmaLauncherApp
        // T-214 (P-04): the call screen is now in front; a ringing call no longer needs the
        // full-screen heads-up notification, which would sit over that screen.
        org.calmaphone.app.core.telephony.CallNotificationHelper.callScreenVisible = true
        org.calmaphone.app.core.telephony.CalmaInCallService.refreshCallNotification(this)
        // Idempotent and cheap once started; its one real job here is to retry the telephony
        // listener registration that fails until READ_PHONE_STATE is granted in the wizard.
        container.ensureCoreServicesRunning()
        org.calmaphone.app.core.system.MorningActivityTracker.recordActivity(this)
        container.volumeLockManager.enforceVolume()
        container.systemUiController.applyImmersiveMode(this)

        // U-09: feature states only ever recomputed inside the wizard and the permissions screen,
        // so a permission or role granted through the OS -- the caregiver walking into Android
        // Settings, or an OEM autostart list -- left every feature judged on stale data until one
        // of those screens was reopened. Refresh on return to the app.
        //
        // Off the main thread on purpose: recomputing walks the whole catalog and issues a
        // permission check per entry, which must not sit on the resume path of the Home launcher.
        lifecycleScope.launch(Dispatchers.Default) {
            runSuspendCatchingNonCancellation("MainActivity", "Could not refresh feature states on resume") {
                container.featureStateManager.refreshSystemPermissions()
            }
        }

        // SEC-13 / T-183: Clean up stale voice notes (>30 min), revoke expired URI grants (>=10 min),
        // and delete contact_photos residue off the main thread.
        lifecycleScope.launch(Dispatchers.IO) {
            runSuspendCatchingNonCancellation("MainActivity", "Could not clean up stale audios and grants on resume") {
                AudioRecorderHelper.cleanupStaleAudiosAndGrants(this@MainActivity)
            }
        }

        // MZ-03 / T-190: Check trial expiration status on resume and notify caregiver if needed.
        // T-301: never with Premium switched off (there is no trial to warn about).
        try {
            checkTrialExpiryOnResume(this, container.entitlementManager.state.value)
        } catch (e: Exception) {
            Log.w("MainActivity", "Could not check trial expiry warning on resume", e)
        }

        // If device has a secure Android lock and system keyguard is already unlocked,
        // dismiss the internal lock screen.
        if (SystemStateProbe.hasSystemLockScreen(this) && !container.keyguardController.isKeyguardLocked) {
            isInternalLocked = false
            updateLockScreenWindowFlags(anyCallInProgress())
        }

        if (app.isSafeMode) {
            if (container.devicePolicyController.isDeviceOwner()) {
                container.devicePolicyController.pauseLockTaskMode(this)
                container.devicePolicyController.liftSafeBootRestriction()
            }
            container.nonDeviceOwnerKioskGuard.detachTopEdgeOverlay()
        } else {
            // M-03: containment decisions belong to KioskCoordinator; the Activity says when.
            // False means the system's own setup wizard is still running and confining now would
            // collide with ManagedProvisioning; it is retried on the next resume.
            if (!kiosk.onActivityResumed(this, container.nonDeviceOwnerKioskGuard)) return

            // In Device Owner mode, acquire dialer role programmatically via DPM on API 34+;
            // below API 34 (or on DPM failure), only prompt the caregiver inside admin routes or first config,
            // never interrupting the senior on the home screen.
            val store = container.settingsStore
            if (container.devicePolicyController.isDeviceOwner() &&
                !hasRequestedDialerRole &&
                store.now(org.calmaphone.app.core.settings.SettingsCatalog.INCALL_DIALER_ENABLED) &&
                DIALER_ROLE_REQUEST_MARK !in store.now(org.calmaphone.app.core.settings.SettingsCatalog.REQUESTED_PERMISSIONS) &&
                !org.calmaphone.app.core.telephony.CalmaInCallService.isDefaultDialer(this)
            ) {
                if (container.devicePolicyController.setDefaultDialer(packageName)) {
                    hasRequestedDialerRole = true
                    lifecycleScope.launch {
                        store.update(org.calmaphone.app.core.settings.SettingsCatalog.REQUESTED_PERMISSIONS) { it + DIALER_ROLE_REQUEST_MARK }
                    }
                } else if (currentScreenRoute in adminRoutes) {
                    hasRequestedDialerRole = true
                    lifecycleScope.launch {
                        store.update(org.calmaphone.app.core.settings.SettingsCatalog.REQUESTED_PERMISSIONS) { it + DIALER_ROLE_REQUEST_MARK }
                    }
                    try {
                        org.calmaphone.app.core.telephony.CalmaInCallService.requestDefaultDialer(this)
                    } catch (e: Exception) {
                        Log.e("MainActivity", "Failed to request default dialer", e)
                    }
                }
            }

            org.calmaphone.app.features.calmawa.di.CalmaWaContainer.getInstance(this).callAutoHangupManager.onAppResumed(this)
        }
    }

    /**
     * Re-arms SCREEN PINNING in Non-Device Owner mode.
     *
     * Enforces DISABLE_EXPAND at SystemUI level to block notification pull-down.
     */
    private fun reArmScreenPinningIfNeeded() = kiosk.reArmScreenPinningIfNeeded(this)

    /**
     * Releases screen pinning before opening ANY external screen.
     *
     * While pinned, Android forbids any other task from foregrounding. Releasing it here ensures
     * settings, permission dialogs, update installer, or SIM PIN screens open correctly.
     */
    private fun pauseKioskForExternalIntent(intent: Intent) = kiosk.pauseForExternalIntent(this, intent)



    /**
     * B-06 / DP-01: when this Activity last started an authorized activity (our own activities like
     * the camera, or allowlisted external apps like WhatsApp/Maps/dialer). Starting any activity
     * delivers onUserLeaveHint, whose Device Owner branch re-fronts MainActivity.
     * We ignore the leave hint that this authorized launch produces.
     */
    private var allowedActivityLaunchAt = 0L

    private inline fun launchGuarded(intent: Intent, launch: () -> Unit) {
        val targetPkg = intent.component?.packageName
            ?: intent.`package`
            ?: intent.resolveActivity(packageManager)?.packageName

        if (intent.component?.packageName == packageName ||
            (targetPkg != null && container.devicePolicyController.isDeviceOwner() && container.devicePolicyController.isLockTaskPackageAllowed(targetPkg))
        ) {
            allowedActivityLaunchAt = android.os.SystemClock.elapsedRealtime()
        }
        pauseKioskForExternalIntent(intent)
        try {
            launch()
        } catch (e: RuntimeException) {
            kiosk.resumeAfterFailedLaunch(this)
            throw e
        }
    }

    override fun startActivity(intent: Intent) {
        launchGuarded(intent) { super.startActivity(intent) }
    }

    override fun startActivity(intent: Intent, options: android.os.Bundle?) {
        launchGuarded(intent) { super.startActivity(intent, options) }
    }

    /**
     * Overridden despite deprecation: intercept point for Compose `ActivityResultLauncher`
     * to release screen pinning before external system activity launches.
     */
    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: android.os.Bundle?) {
        launchGuarded(intent) { super.startActivityForResult(intent, requestCode, options) }
    }

    override fun onPause() {
        super.onPause()
        val app = application as CalmaLauncherApp
        // Not re-posted here: the person has seen the call, and re-arming the full-screen intent
        // on every pause would wake the screen again each time they turn it off while it rings.
        org.calmaphone.app.core.telephony.CallNotificationHelper.callScreenVisible = false
        if (!app.isSafeMode) {
            org.calmaphone.app.features.calmawa.di.CalmaWaContainer.getInstance(this).callAutoHangupManager.onAppPaused()
        }
        if (!container.devicePolicyController.isDeviceOwner()) {
            container.nonDeviceOwnerKioskGuard.detachTopEdgeOverlay()
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val app = application as CalmaLauncherApp
        // Keep in-call screen in front if an active call is ongoing and we are the default dialer.
        if (app.callStateFlow.value != null &&
            org.calmaphone.app.core.telephony.CalmaInCallService.isDefaultDialer(this)
        ) {
            val intent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            startActivity(intent)
            return
        }
        // B-06 / DP-01: leaving for one of our own activities (the camera) or an allowlisted external app is not leaving the kiosk.
        if (android.os.SystemClock.elapsedRealtime() - allowedActivityLaunchAt < OWN_LAUNCH_WINDOW_MS) return
        // Do not intercept if admin paused kiosk mode for system settings or if safe mode is active.
        if (!container.devicePolicyController.isLockTaskPaused() && !anyCallInProgress() && !app.isSafeMode) {
            container.systemUiController.collapseStatusBar(this)
            if (container.devicePolicyController.isDeviceOwner()) {
                // In Device Owner mode, return to front immediately
                val intent = Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                startActivity(intent)
            } else {
                // In Non-Device Owner mode, force collapse of system shade or dialogs
                container.nonDeviceOwnerKioskGuard.handleFocusLost(this)
            }
        }
    }

    /**
     * Something took the screen from the launcher; decide whether to take it back.
     *
     * The broadcast that used to live here was `ACTION_CLOSE_SYSTEM_DIALOGS`, sent raw and
     * unguarded. Android 12 stopped honouring it from third-party apps, so on every single focus
     * loss it produced nothing but `Permission Denial: ... requires BROADCAST_CLOSE_SYSTEM_DIALOGS`
     * in the log -- while `SystemUiController.collapseStatusBar`, two lines away, had already been
     * taught to skip it on API 31+. The Activity was bypassing its own version guard to call a
     * dead API. It goes through the controller now. Nothing here closes the shade on 12+ without
     * Device Owner or screen pinning -- see NonDeviceOwnerKioskGuard.handleFocusLost, which
     * records what was measured and why the obvious workaround does not work.
     *
     * The early return is the important part: a live call and an authorised admin excursion both
     * legitimately own the screen, and neither may be interrupted (C-28).
     */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        val app = application as CalmaLauncherApp
        val secondsSinceUnlock = (System.currentTimeMillis() - lastUnlockTime) / 1000
        container.systemUiController.handleWindowFocusChanged(this, hasFocus, secondsSinceUnlock)

        if (hasFocus) return
        if (container.devicePolicyController.isLockTaskPaused() || anyCallInProgress() || app.isSafeMode) return

        container.systemUiController.collapseStatusBar(this)
        container.systemUiController.applyImmersiveMode(this)

        if (!container.devicePolicyController.isDeviceOwner()) {
            container.nonDeviceOwnerKioskGuard.handleFocusLost(this)
        }
    }

    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (hardwareKeyInterceptor.dispatchKeyEvent(event)) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_INTERNAL_LOCKED, isInternalLocked)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        (application as? CalmaLauncherApp)?.reResolveCatalogStrings(this)
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(screenOnReceiver)
        } catch (e: Exception) {
            Log.d("MainActivity", "screenOnReceiver already unregistered", e)
        }
    }

}
