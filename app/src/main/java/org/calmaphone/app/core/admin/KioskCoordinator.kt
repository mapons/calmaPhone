package org.calmaphone.app.core.admin

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.util.Log
import org.calmaphone.app.core.contracts.IDevicePolicyController
import org.calmaphone.app.core.policy.SystemStateProbe
import org.calmaphone.app.core.policy.lock.ILockTaskController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Owns kiosk containment for the launcher Activity (M-03).
 *
 * This lived inside `MainActivity`, which was 1,339 lines carrying four broadcast receivers, the
 * kiosk state machine, the window flags, the navigation graph and the bottom bar. The kiosk rules
 * are the hardest part of this app to reason about -- they decide whether the senior can leave the
 * launcher, and getting them wrong strands somebody on a screen they cannot escape -- and they
 * were the part hardest to find.
 *
 * The Activity is still the one that resumes and pauses; what moves here is what it should decide
 * when it does, and the settings it needs cached to decide it.
 */
class KioskCoordinator(
    private val policy: IDevicePolicyController,
    private val lockTask: ILockTaskController,
    private val isDefaultHomeProvider: (Context) -> Boolean = { SystemStateProbe.isDefaultHome(it) },
    private val lockTaskModeStateProvider: (Activity) -> Int = { activity ->
        val am = activity.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        am?.lockTaskModeState ?: ActivityManager.LOCK_TASK_MODE_NONE
    },
    private val clock: () -> Long = { android.os.SystemClock.elapsedRealtime() }
) {

    /** The caregiver switched kiosk off entirely; nothing is confined. */
    @Volatile
    var isKioskEnabled = true
        private set

    /** Screen pinning: an explicit caregiver choice, off by default. */
    @Volatile
    var isPinningEnabled = false
        private set

    /**
     * External apps are reachable, which makes pinning unusable (K-01).
     *
     * Kept as a separate flag from the invariant in `SettingsInvariants` because this is a cache
     * of what the setting says, read on a lifecycle callback where suspending is not an option.
     */
    @Volatile
    var isExternalAppsEnabled = false
        private set

    /** The current Compose route belongs to the caregiver's admin section. */
    @Volatile
    var isOnAdminRoute = false
        private set

    /** The current Compose route is the senior's Home screen. Defaults to true on launch. */
    @Volatile
    var isOnHomeRoute = true
        private set

    /**
     * Latch recording that the system pinning confirmation dialog was dismissed by the user.
     * Prevents repeatedly harassing the senior on the Home screen until a caregiver enters admin.
     */
    @Volatile
    var isPinningDismissedByUser = false
        private set

    /** When the last screen pinning re-arm attempt was made on Home. */
    @Volatile
    var lastHomeRearmAttemptAt = 0L
        private set

    /** When pinning was configured/enabled, for health duration tracking. */
    @Volatile
    var pinningConfiguredAt = 0L
        private set

    /** Whether a re-arm attempt on Home is awaiting outcome. */
    @Volatile
    var rearmPending = false
        private set

    fun onRouteChanged(isAdminRoute: Boolean, isHomeRoute: Boolean = false) {
        isOnAdminRoute = isAdminRoute
        isOnHomeRoute = isHomeRoute
        if (isAdminRoute) {
            // When caregiver enters admin, reset the senior dismissal latch so caregiver
            // can re-arm or see health warnings update upon fixing.
            isPinningDismissedByUser = false
        }
    }

    fun onRouteChanged(route: String, adminRoutes: Set<String> = emptySet()) {
        onRouteChanged(isAdminRoute = route in adminRoutes, isHomeRoute = route == "home")
    }

    /**
     * Starts caching the three settings this coordinator decides with.
     *
     * Three flows rather than the settings facade: `IPinSecurityManager` is a composite of about
     * sixty members (M-04), and taking it here would mean this object could reach the PIN hash and
     * every other switch in order to read three booleans -- and that a test of these rules would
     * have to supply all sixty.
     *
     * @param onPinningEnabledOnAdminRoute invoked when pinning is switched on while the caregiver
     *   is already inside admin -- the one moment Android's confirmation dialog may be raised.
     */
    fun observeSettings(
        scope: CoroutineScope,
        kioskEnabled: Flow<Boolean>,
        pinningEnabled: Flow<Boolean>,
        externalAppsEnabled: Flow<Boolean>,
        activity: Activity,
        onPinningEnabledOnAdminRoute: () -> Unit
    ) {
        scope.launch {
            kioskEnabled.collect { isKioskEnabled = it }
        }
        scope.launch {
            externalAppsEnabled.collect { isExternalAppsEnabled = it }
        }
        scope.launch {
            pinningEnabled.collect { enabled ->
                isPinningEnabled = enabled
                if (enabled) {
                    if (pinningConfiguredAt == 0L) {
                        pinningConfiguredAt = clock()
                    }
                } else {
                    pinningConfiguredAt = 0L
                    isPinningDismissedByUser = false
                    rearmPending = false
                }
                if (policy.isDeviceOwner()) return@collect
                if (enabled && isOnAdminRoute) {
                    onPinningEnabledOnAdminRoute()
                } else if (!enabled) {
                    // C-20: only screen pinning is a function of this setting. The shade-guard
                    // overlay is NOT: its lifecycle belongs to onResume/onPause. Detaching it here
                    // tore down, on every process start, the overlay onResume had just attached --
                    // PINNING_ENABLED defaults to false, so the flow's first (and, with
                    // distinctUntilChanged, only) emission always ran this branch.
                    lockTask.stop(activity)
                }
            }
        }
    }

    /**
     * Re-arms screen pinning in non-Device-Owner mode.
     *
     * In admin, the caregiver is present, so pinning is armed directly.
     * Outside admin (on the senior's Home screen), re-arming is only attempted if:
     * - The app is the default HOME app (otherwise trapping the senior)
     * - The senior has not already dismissed the confirmation dialog
     * - The attempt is rate-limited to at most once per [REARM_RATE_LIMIT_MS] (avoiding dialog spam)
     */
    fun reArmScreenPinningIfNeeded(activity: Activity): Boolean {
        // DP-06: Maintenance mode active: do not re-arm lock task during the window.
        if (isMaintenanceModeActive) {
            val remaining = maintenanceModeExpiresAt - clock()
            if (remaining > 0) {
                Log.d(TAG, "Maintenance mode active (${remaining}ms remaining); skipping rearm")
                return true
            } else {
                exitMaintenanceMode(activity)
            }
        }

        if (!isKioskEnabled) return false
        if (!isPinningEnabled) return false
        if (isExternalAppsEnabled) return false

        val lockTaskModeState = lockTaskModeStateProvider(activity)
        if (lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE && !lockTask.isPaused) {
            isPinningDismissedByUser = false
            rearmPending = false
            return true
        }

        if (!isOnAdminRoute) {
            if (!isOnHomeRoute) {
                return false
            }
            if (!isDefaultHomeProvider(activity)) {
                return false
            }
            if (isPinningDismissedByUser) {
                return false
            }
            val now = clock()
            if (lastHomeRearmAttemptAt != 0L && now - lastHomeRearmAttemptAt < REARM_RATE_LIMIT_MS) {
                return false
            }
            lastHomeRearmAttemptAt = now
            rearmPending = true
        }

        // Escape hatch: returning from a system screen unpauses and re-arms.
        if (lockTask.isPaused) {
            lockTask.resume(activity)
            return true
        }

        return lockTask.start(activity)
    }

    /**
     * Releases containment before ANY external screen opens.
     *
     * While pinned, Android forbids another task from coming to the foreground, so settings,
     * permission dialogs, the update installer and the SIM PIN screen would silently fail to
     * appear.
     */
    /** DP-06: Maintenance mode: temporary lift of lock task with auto-restore. */
    private val _isMaintenanceModeActive = MutableStateFlow(false)
    val isMaintenanceModeActiveFlow: StateFlow<Boolean> = _isMaintenanceModeActive.asStateFlow()

    val isMaintenanceModeActive: Boolean
        get() = _isMaintenanceModeActive.value

    @Volatile
    var maintenanceModeExpiresAt = 0L
        private set

    private var maintenanceJob: Job? = null

    fun enterMaintenanceMode(
        scope: CoroutineScope,
        activity: Activity,
        durationMs: Long = DEFAULT_MAINTENANCE_WINDOW_MS,
        onAutoRestore: () -> Unit = {}
    ) {
        _isMaintenanceModeActive.value = true
        maintenanceModeExpiresAt = clock() + durationMs
        policy.setAccountModificationAllowed(true)
        policy.pauseLockTaskMode(activity)
        lockTask.pause(activity)
        Log.i(TAG, "Entered maintenance mode for ${durationMs}ms; lock task paused and account modification unlocked")

        maintenanceJob?.cancel()
        maintenanceJob = scope.launch {
            delay(durationMs)
            exitMaintenanceMode(activity)
            onAutoRestore()
        }
    }

    fun exitMaintenanceMode(activity: Activity) {
        maintenanceJob?.cancel()
        maintenanceJob = null
        _isMaintenanceModeActive.value = false
        maintenanceModeExpiresAt = 0L
        Log.i(TAG, "Exiting maintenance mode; restoring kiosk containment")
        policy.setAccountModificationAllowed(false)
        if (policy.isLockTaskPaused()) {
            policy.resumeLockTaskMode(activity)
        }
        if (lockTask.isPaused) {
            lockTask.resume(activity)
        }
    }

    /**
     * Releases containment before opening external screens.
     *
     * DP-01: In Device Owner mode, if the target package is allowlisted, Lock Task remains
     * active so the external app joins the task without exposing Recents or the power menu.
     */
    fun pauseForExternalIntent(activity: Activity, intent: Intent) {
        // Destinations inside this app stay inside the pinned task.
        if (intent.component?.packageName == activity.packageName) return

        if (policy.isDeviceOwner()) {
            val targetPkg = intent.component?.packageName
                ?: intent.`package`
                ?: intent.resolveActivity(activity.packageManager)?.packageName
            if (targetPkg != null && policy.isLockTaskPackageAllowed(targetPkg)) {
                Log.d(TAG, "Target package $targetPkg is allowlisted; keeping lock task active")
                return
            }
        }

        pauseForSystemScreen(activity)
    }

    fun pauseForSystemScreen(activity: Activity) = KioskGate.releaseForSystemScreen(activity)

    /**
     * B-12: undoes [pauseForExternalIntent] when the launch it prepared for threw (for example
     * ActivityNotFoundException with WhatsApp uninstalled). MainActivity never paused, so onResume
     * would never re-arm, and the leave-hint and focus guards stand down while the pause latch is
     * set: containment stayed off until the next screen cycle.
     */
    fun resumeAfterFailedLaunch(activity: Activity) {
        if (policy.isLockTaskPaused()) policy.resumeLockTaskMode(activity)
        if (lockTask.isPaused) lockTask.resume(activity)
    }

    /**
     * What to do on resume, once the system's own setup is out of the way.
     *
     * @return false when the device is still in OOBE and containment must wait.
     */
    fun onActivityResumed(activity: Activity, guard: NonDeviceOwnerKioskGuard): Boolean {
        if (!ProvisioningStateHelper.isUserSetupComplete(activity)) {
            Log.i(TAG, "OOBE in progress: postponing kiosk mode until system setup completes")
            return false
        }

        // DP-06: Maintenance mode active: do not re-arm lock task during the window.
        if (isMaintenanceModeActive) {
            val remaining = maintenanceModeExpiresAt - clock()
            if (remaining > 0) {
                Log.d(TAG, "Maintenance mode active (${remaining}ms remaining); skipping lock task enforcement")
                return true
            } else {
                exitMaintenanceMode(activity)
            }
        }

        // C-05: the pause MUST be cleared before the Device Owner split. It is a process-wide
        // latch gating the whole non-Device-Owner software guard -- the overlay, the leave-hint
        // re-confinement and the focus-loss recovery. Clearing it only inside the Device Owner
        // branch meant that in non-Device-Owner mode a single excursion disabled containment until
        // the process died, and being the Home app it essentially never dies.
        if (policy.isLockTaskPaused()) {
            Log.i(TAG, "Returned from a system screen: resuming kiosk mode")
            policy.resumeLockTaskMode(activity)
        }

        if (policy.isDeviceOwner()) {
            policy.startLockTaskMode(activity)
            guard.detachTopEdgeOverlay()
        } else {
            val lockTaskModeState = lockTaskModeStateProvider(activity)
            if (rearmPending) {
                if (lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE) {
                    isPinningDismissedByUser = false
                    rearmPending = false
                } else {
                    // System pinning confirmation dialog was dismissed without pinning
                    isPinningDismissedByUser = true
                    rearmPending = false
                    Log.i(TAG, "Screen pinning confirmation dialog was dismissed by user on Home")
                }
            } else if (lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE) {
                isPinningDismissedByUser = false
            }

            if (isOnAdminRoute || (isOnHomeRoute && !isPinningDismissedByUser && isDefaultHomeProvider(activity))) {
                reArmScreenPinningIfNeeded(activity)
            }
            if (!policy.isLockTaskPaused()) {
                guard.attachTopEdgeOverlay()
            }
        }
        return true
    }

    val isPinningConfigured: Boolean
        get() = !policy.isDeviceOwner() && isKioskEnabled && isPinningEnabled && !isExternalAppsEnabled

    /**
     * Health warning state: pinning is configured ON by the caregiver, but containment
     * is not currently active (either dismissed by the senior or unengaged for > [thresholdMs]).
     */
    fun isPinningHealthWarning(
        context: Context? = null,
        thresholdMs: Long = PINNING_UNENGAGED_THRESHOLD_MS
    ): Boolean {
        if (!isPinningConfigured) return false
        val state = if (context is Activity) {
            lockTaskModeStateProvider(context)
        } else if (context != null) {
            (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.lockTaskModeState
                ?: ActivityManager.LOCK_TASK_MODE_NONE
        } else {
            ActivityManager.LOCK_TASK_MODE_NONE
        }
        if (state != ActivityManager.LOCK_TASK_MODE_NONE) return false

        if (isPinningDismissedByUser) return true
        val configuredAt = pinningConfiguredAt
        if (configuredAt == 0L) return false
        return (clock() - configuredAt) >= thresholdMs
    }

    companion object {
        const val TAG = "KioskCoordinator"
        const val REARM_RATE_LIMIT_MS = 60_000L
        const val PINNING_UNENGAGED_THRESHOLD_MS = 120_000L
        const val DEFAULT_MAINTENANCE_WINDOW_MS = 300_000L // 5 minutes
    }
}
