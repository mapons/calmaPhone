package org.calmaphone.app.core.di

import android.app.Activity
import android.content.Context
import org.calmaphone.app.core.admin.DeviceOwnerPolicyManager
import org.calmaphone.app.core.admin.PinSecurityManager
import org.calmaphone.app.core.admin.SystemUiController
import org.calmaphone.app.core.audio.VolumeLockManager
import org.calmaphone.app.core.contracts.IDevicePolicyController
import org.calmaphone.app.core.policy.lock.DeviceOwnerLockTask
import org.calmaphone.app.core.policy.lock.ILockTaskController
import org.calmaphone.app.core.policy.lock.ScreenPinningLockTask
import org.calmaphone.app.core.contracts.IPinSecurityManager
import org.calmaphone.app.core.contracts.ISystemUiController
import org.calmaphone.app.core.data.CallLogRepository
import org.calmaphone.app.core.data.ContactsRepository
import org.calmaphone.app.core.data.IPendingActivityRepository
import org.calmaphone.app.core.data.LocalCallHistoryStore
import org.calmaphone.app.core.data.PendingActivityRepository
import org.calmaphone.app.core.data.SmsRepository
import org.calmaphone.app.core.sensors.ScreenLockHelper
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.sensors.WakeSensorService
import org.calmaphone.app.core.telephony.NetworkStatusHelper
import org.calmaphone.app.core.telephony.TelephonyCallManager
import org.calmaphone.app.core.tts.SeniorTtsManager

interface AppContainer {
    val devicePolicyController: IDevicePolicyController

    /**
     * Single source of truth for settings: all configurations read/write here,
     * and remote management interfaces here. `pinSecurityManager` serves as typed facade.
     */
    val settingsStore: SettingsStore
    val pinSecurityManager: IPinSecurityManager

    /**
     * The segregated halves of [pinSecurityManager] (M-04).
     *
     * `IPinSecurityManager` is a composite of four contracts and about sixty members, so anything
     * that took it could reach anything -- a screen that only needed to read the clock format also
     * held the PIN hash, the lockout counter and every kiosk switch. The interfaces already
     * existed; they were simply never offered on their own.
     *
     * All four resolve to the same instance. Take the narrowest one that covers what you need, so
     * that what a class can touch is visible in its constructor.
     */
    val securityManager: org.calmaphone.app.core.contracts.ISecurityManager
    val integratedAppsSettings: org.calmaphone.app.core.contracts.IIntegratedAppsSettings
    val deviceSettings: org.calmaphone.app.core.contracts.IDeviceSettings
    val sensorSettings: org.calmaphone.app.core.contracts.ISensorSettings
    val lockTaskController: ILockTaskController
    val systemUiController: ISystemUiController
    val ttsManager: SeniorTtsManager
    val contactsRepository: ContactsRepository
    val localCallHistoryStore: LocalCallHistoryStore
    val callLogRepository: CallLogRepository
    val smsRepository: SmsRepository
    val pendingActivityRepository: IPendingActivityRepository
    val volumeLockManager: VolumeLockManager
    val ringtonePlayer: org.calmaphone.app.core.audio.RingtonePlayer
    val wakeSensorService: WakeSensorService
    val screenLockHelper: ScreenLockHelper
    val telephonyCallManager: TelephonyCallManager
    val networkStatusHelper: NetworkStatusHelper
    val nonDeviceOwnerKioskGuard: org.calmaphone.app.core.admin.NonDeviceOwnerKioskGuard
    val kioskCoordinator: org.calmaphone.app.core.admin.KioskCoordinator
    val installedAppsRepository: org.calmaphone.app.core.data.InstalledAppsRepository
    val keyguardController: org.calmaphone.app.core.contracts.IKeyguardController

    /**
     * Centralized manager for dynamic feature toggles and cascading permission gating.
     */
    val featureStateManager: org.calmaphone.app.core.policy.features.IFeatureStateManager

    /**
     * The store, behind a contract so entitlement logic is testable without Google Play (M-06).
     * With Premium switched off it is a stand-in that never connects (T-301, [createEntitlement]).
     */
    val billingGateway: org.calmaphone.app.core.contracts.IBillingGateway

    /**
     * Whether Premium is unlocked -- trial, purchase or activation code -- and how to unlock it.
     * With Premium switched off everything is unlocked and nothing is ever written (T-301).
     */
    val entitlementManager: org.calmaphone.app.core.contracts.IEntitlementManager

    /**
     * Coroutine dispatchers for testable asynchronous execution.
     */
    val dispatchers: DispatcherProvider

    /**
     * Application-wide coroutine scope.
     */
    val appScope: kotlinx.coroutines.CoroutineScope

    /**
     * Idempotent boot and recovery initialization of core background services.
     */
    fun ensureCoreServicesRunning()
}

/** The store and the entitlement verdict built on it, handed out as a pair (T-301). */
internal class EntitlementWiring(
    val billingGateway: org.calmaphone.app.core.contracts.IBillingGateway,
    val entitlementManager: org.calmaphone.app.core.contracts.IEntitlementManager
)

/**
 * Builds the billing/entitlement wiring for this build.
 *
 * Open-source distribution ships with [premiumEnabled] false and [DisabledBillingGateway] as the
 * default so zero proprietary billing SDK is bundled and every feature stays unlocked.
 */
internal fun createEntitlement(
    context: Context,
    store: SettingsStore,
    premiumEnabled: Boolean = org.calmaphone.app.core.policy.Distribution.PREMIUM_ENABLED,
    playGateway: () -> org.calmaphone.app.core.contracts.IBillingGateway = {
        org.calmaphone.app.core.licensing.DisabledBillingGateway()
    }
): EntitlementWiring {
    if (!premiumEnabled) {
        val gateway = org.calmaphone.app.core.licensing.DisabledBillingGateway()
        return EntitlementWiring(
            billingGateway = gateway,
            entitlementManager = org.calmaphone.app.core.licensing.DisabledEntitlementManager(gateway)
        )
    }
    val gateway = playGateway()
    return EntitlementWiring(
        billingGateway = gateway,
        entitlementManager = org.calmaphone.app.core.licensing.EntitlementManager(
            store = store,
            gateway = gateway,
            verifier = org.calmaphone.app.core.licensing.ActivationCodeVerifier(
                org.calmaphone.app.BuildConfig.LICENSE_PUBLIC_KEY,
                revokedSerials = org.calmaphone.app.core.licensing.CodeRevocationList.load(context)
            ),
            deviceId = org.calmaphone.app.core.licensing.DeviceIdentity.of(context)
        )
    )
}

class DefaultAppContainer(
    private val context: Context,
    customAppScope: kotlinx.coroutines.CoroutineScope? = null
) : AppContainer {

    override val dispatchers: DispatcherProvider by lazy {
        DefaultDispatcherProvider()
    }

    override val appScope: kotlinx.coroutines.CoroutineScope = customAppScope
        ?: kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + dispatchers.main)

    override fun ensureCoreServicesRunning() {
        if (!android.os.Build.FINGERPRINT.contains("robolectric", ignoreCase = true)) {
            runCatching { volumeLockManager.startEnforcement() }
                .onFailure { android.util.Log.e("AppContainer", "Could not start volume enforcement", it) }
        }
        if (devicePolicyController.isDeviceOwner()) {
            runCatching { wakeSensorService.startListening() }
                .onFailure { android.util.Log.e("AppContainer", "Could not start wake sensors", it) }
        }
        runCatching { telephonyCallManager.startListening() }
            .onFailure { android.util.Log.e("AppContainer", "Could not start telephony monitoring", it) }
        runCatching { networkStatusHelper.startMonitoring() }
            .onFailure { android.util.Log.e("AppContainer", "Could not start network monitoring", it) }
        // T-214 (P-08): first registered at process start, before the wizard grants READ_CONTACTS,
        // so it failed and was never retried: contacts added in another app waited for the
        // 10-minute cache TTL. Idempotent once registered.
        runCatching { contactsRepository.startObservingChanges() }
            .onFailure { android.util.Log.e("AppContainer", "Could not observe contact changes", it) }
    }

    override val featureStateManager: org.calmaphone.app.core.policy.features.IFeatureStateManager by lazy {
        org.calmaphone.app.core.policy.features.FeatureStateManager(
            context = context,
            store = settingsStore,
            entitlement = entitlementManager.state
        )
    }

    /** T-301: built together, so the manager always sits on the gateway it is handed out with. */
    private val entitlementWiring: EntitlementWiring by lazy {
        createEntitlement(context = context, store = settingsStore)
    }

    override val billingGateway: org.calmaphone.app.core.contracts.IBillingGateway
        get() = entitlementWiring.billingGateway

    override val entitlementManager: org.calmaphone.app.core.contracts.IEntitlementManager
        get() = entitlementWiring.entitlementManager

    override val installedAppsRepository: org.calmaphone.app.core.data.InstalledAppsRepository by lazy {
        org.calmaphone.app.core.data.InstalledAppsRepository(context)
    }

    /**
     * K-02: one pause flag for the whole process, shared by the policy manager and the lock-task
     * controller. They each kept their own and drifted, so containment stayed released after any
     * excursion until a caregiver opened the admin console.
     */
    private val lockTaskPauseState = org.calmaphone.app.core.policy.lock.LockTaskPauseState()

    private fun getKioskAllowedExternalPackages(): List<String> {
        return try {
            val settings = pinSecurityManager.homeSettingsNow()
            (settings.visibleApps + settings.favoriteApps).toList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    override val devicePolicyController: IDevicePolicyController by lazy {
        DeviceOwnerPolicyManager(
            context = context,
            pauseState = lockTaskPauseState,
            allowedPackagesProvider = { getKioskAllowedExternalPackages() },
            // T-308: the keyguard follows the caregiver's lock type (padlock or Android's lock).
            padlockEnabledProvider = {
                settingsStore.now(org.calmaphone.app.core.settings.SettingsCatalog.LOCKSCREEN_ENABLED)
            }
        )
    }

    override val settingsStore: SettingsStore by lazy {
        SettingsStore(context)
    }

    // Singleton instance: SettingsStore maintains synchronous snapshot of
    // preferences required on Home first frame. Two instances would risk inconsistency.
    override val pinSecurityManager: IPinSecurityManager by lazy {
        PinSecurityManager(settingsStore)
    }

    // M-04: the same instance, offered through each of the contracts it already implements.
    override val securityManager: org.calmaphone.app.core.contracts.ISecurityManager
        get() = pinSecurityManager
    override val integratedAppsSettings: org.calmaphone.app.core.contracts.IIntegratedAppsSettings
        get() = pinSecurityManager
    override val deviceSettings: org.calmaphone.app.core.contracts.IDeviceSettings
        get() = pinSecurityManager
    override val sensorSettings: org.calmaphone.app.core.contracts.ISensorSettings
        get() = pinSecurityManager

    /**
     * Kiosk confinement strategy, selected according to device provisioning status.
     *
     * C-23: the mode decision is re-evaluated on EVERY call, not frozen when the graph is built.
     * Device Owner status is live everywhere else in the app (`isDeviceOwner()` queries the DPM each
     * time), and it can change within a single process: `clearDeviceOwnerAndResetLauncher` revokes
     * it without restarting. Freezing the strategy meant that after that flow the controller stayed
     * a `DeviceOwnerLockTask`, whose `start()` throws SecurityException on `setLockTaskPackages`,
     * swallows it and returns false -- so the caregiver could switch screen pinning on, see the
     * switch read ON, and have nothing arm until the process restarted.
     *
     * The delegate owns the paused flag itself rather than reading it from whichever strategy
     * happens to be selected: a pause taken through KioskGate before a Device Owner change would
     * otherwise be silently lost, re-arming containment on top of a foregrounded system screen.
     */
    private val deviceOwnerLockTask: DeviceOwnerLockTask by lazy {
        DeviceOwnerLockTask(
            context = context,
            adminComponent = org.calmaphone.app.core.admin.LauncherDeviceAdminReceiver.getComponentName(context),
            dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? android.app.admin.DevicePolicyManager,
            defaultAllowedPackages = org.calmaphone.app.core.admin.DeviceOwnerPolicyManager.DEFAULT_LOCK_TASK_PACKAGES,
            allowedPackagesProvider = { getKioskAllowedExternalPackages() },
            policyManager = devicePolicyController as? org.calmaphone.app.core.admin.DeviceOwnerPolicyManager
        )
    }

    private val screenPinningLockTask: ScreenPinningLockTask by lazy { ScreenPinningLockTask(context) }

    override val lockTaskController: ILockTaskController by lazy {
        object : ILockTaskController {
            private fun current(): ILockTaskController =
                if (devicePolicyController.isDeviceOwner()) deviceOwnerLockTask else screenPinningLockTask

            override fun start(activity: Activity, allowedPackages: List<String>): Boolean {
                if (lockTaskPauseState.isPaused) return false
                return current().start(activity, allowedPackages)
            }

            override fun stop(activity: Activity) {
                lockTaskPauseState.resume()
                current().stop(activity)
            }

            override fun pause(activity: Activity) {
                // stop(), not the strategies' own pause(): the shared state is the single owner of
                // the paused flag. Setting each strategy's internal flag would leave a stale
                // `paused` on whichever one is not selected, and since their start() early-returns
                // while paused, a later Device Owner change would silently refuse to re-arm.
                lockTaskPauseState.pause()
                current().stop(activity)
            }

            override fun resume(activity: Activity) {
                // Only the strategy that is live NOW is re-armed. Resuming both would call
                // ScreenPinningLockTask.start() on a Device Owner device, raising Android's
                // screen-pinning confirmation dialog on the senior home screen, which this product
                // forbids -- and DeviceOwnerLockTask.start() on a non-provisioned one.
                lockTaskPauseState.resume()
                current().start(activity)
            }

            override val isPaused: Boolean
                get() = lockTaskPauseState.isPaused
        }
    }

    override val systemUiController: ISystemUiController by lazy {
        SystemUiController()
    }

    override val nonDeviceOwnerKioskGuard: org.calmaphone.app.core.admin.NonDeviceOwnerKioskGuard by lazy {
        org.calmaphone.app.core.admin.NonDeviceOwnerKioskGuard(
            context = context,
            devicePolicyController = devicePolicyController,
            systemUiController = systemUiController
        )
    }

    override val kioskCoordinator: org.calmaphone.app.core.admin.KioskCoordinator by lazy {
        org.calmaphone.app.core.admin.KioskCoordinator(
            policy = devicePolicyController,
            lockTask = lockTaskController
        )
    }

    override val ttsManager: SeniorTtsManager by lazy {
        SeniorTtsManager(context)
    }

    override val contactsRepository: ContactsRepository by lazy {
        ContactsRepository(context)
    }

    override val localCallHistoryStore: LocalCallHistoryStore by lazy {
        LocalCallHistoryStore(context)
    }

    override val callLogRepository: CallLogRepository by lazy {
        CallLogRepository(context, contactsRepository, localCallHistoryStore)
    }

    override val smsRepository: SmsRepository by lazy {
        SmsRepository(context, contactsRepository)
    }

    override val pendingActivityRepository: IPendingActivityRepository by lazy {
        PendingActivityRepository(
            context = context,
            callLogRepository = callLogRepository,
            smsRepository = smsRepository,
            deviceSettings = deviceSettings,
            coroutineScope = appScope,
            ioDispatcher = dispatchers.io
        )
    }

    override val volumeLockManager: VolumeLockManager by lazy {
        val adminComponent = org.calmaphone.app.core.admin.LauncherDeviceAdminReceiver.getComponentName(context)
        VolumeLockManager(context, adminComponent, pinSecurityManager, settingsStore)
    }

    override val ringtonePlayer: org.calmaphone.app.core.audio.RingtonePlayer by lazy {
        org.calmaphone.app.core.audio.RingtonePlayer(
            context = context,
            pinSecurityManager = pinSecurityManager,
            volumeLockManager = volumeLockManager
        )
    }

    override val wakeSensorService: WakeSensorService by lazy {
        WakeSensorService(
            context = context,
            devicePolicyController = devicePolicyController,
            settingsStore = settingsStore,
            coroutineScope = appScope
        )
    }

    override val screenLockHelper: ScreenLockHelper by lazy {
        ScreenLockHelper(context)
    }

    override val telephonyCallManager: TelephonyCallManager by lazy {
        TelephonyCallManager(context)
    }

    override val networkStatusHelper: NetworkStatusHelper by lazy {
        NetworkStatusHelper(context)
    }

    override val keyguardController: org.calmaphone.app.core.contracts.IKeyguardController by lazy {
        org.calmaphone.app.core.admin.SystemKeyguardController(
            context = context,
            dpmController = devicePolicyController
        )
    }
}
