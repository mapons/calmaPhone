package org.calmaphone.app.features.home

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import org.calmaphone.app.core.contracts.IPinSecurityManager
import org.calmaphone.app.core.data.CallLogRepository
import org.calmaphone.app.core.data.IPendingActivityRepository
import org.calmaphone.app.core.data.InstalledAppsRepository
import org.calmaphone.app.core.data.SmsRepository
import org.calmaphone.app.core.audio.VolumeLockManager
import org.calmaphone.app.core.policy.features.IFeatureStateManager
import org.calmaphone.app.core.telephony.NetworkStatusHelper
import org.calmaphone.app.IncomingMessageAlert
import org.calmaphone.app.core.di.AppContainerProvider
import org.calmaphone.app.CalmaLauncherApp
import org.calmaphone.app.core.util.SeniorClock
import org.calmaphone.app.R
import org.calmaphone.app.core.data.AppDrawerItem
import org.calmaphone.app.core.data.CallHistoryEntry
import org.calmaphone.app.core.policy.SosPolicy
import org.calmaphone.app.core.policy.SoundState
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.features.calmawa.service.CalmaWaNotificationService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.calmaphone.app.core.util.runSuspendCatchingNonCancellation
import org.calmaphone.app.core.util.catchSuspendNonCancellation
import java.util.Date
import java.util.Locale

sealed class HomeNotificationItem {
    data class UnreadMessages(
        val totalCount: Int,
        val sendersSummary: String,
        val isWhatsApp: Boolean = false,
        /** T-213 R-03: set when every unread belongs to one sender, so a tap opens that chat. */
        val singleSender: String? = null
    ) : HomeNotificationItem()

    data class MissedCalls(
        val totalCount: Int,
        val callerSummary: String,
        val timeAgo: String
    ) : HomeNotificationItem()

    data class LowBatteryAlert(
        val percentage: Int
    ) : HomeNotificationItem()

    data class SilenceRiskAlert(
        val soundState: SoundState
    ) : HomeNotificationItem()

    /**
     * K-05: the phone cannot be reached, and somebody nearby can probably fix it.
     * Airplane mode above all: one tap in the shade puts the device here, and nothing told anyone.
     */
    data class UnreachableAlert(
        val problem: org.calmaphone.app.core.policy.ReachabilityProblem
    ) : HomeNotificationItem()

    class ActiveWhatsAppCall : HomeNotificationItem()

    object SafeModeAlert : HomeNotificationItem()

    enum class CapabilityLossType {
        HOME_ROLE,
        DIALER_ROLE,
        NOTIFICATION_LISTENER
    }

    data class CapabilityAlert(
        val type: CapabilityLossType
    ) : HomeNotificationItem()
}

data class HomeUiState(
    val timeString: String = "",
    val dateString: String = "",
    val batteryPercentage: Int = 100,
    val isCharging: Boolean = false,
    val isWifiConnected: Boolean = false,
    val wifiSignalLevel: Int = 0,
    val hasCellularCoverage: Boolean = true,
    val isAirplaneModeOn: Boolean = false,
    val isSimReady: Boolean = true,
    val isWifiCallingActive: Boolean = false,
    val cellularSignalLevel: Int = 4,
    val soundState: SoundState = SoundState.NORMAL,
    val isSilenceActive: Boolean = false,
    /** The caregiver's switch for the Home silence button. Off by default, like the setting. */
    val isSilenceButtonEnabled: Boolean = false,
    val silenceRemainingMinutes: Int? = null,
    val notificationFeed: List<HomeNotificationItem> = emptyList(),
    val isPhoneEnabled: Boolean = true,
    val isSmsEnabled: Boolean = true,
    val isCameraEnabled: Boolean = true,
    val isCalmaWaEnabled: Boolean = true,
    val isGalleryEnabled: Boolean = true,
    val isContactsAppEnabled: Boolean = false,
    val isUserIdentityEnabled: Boolean = false,
    val isCalmaMapEnabled: Boolean = false,
    /**
     * X-05: features the caregiver switched on that CANNOT work, because a permission they need
     * is missing. Their tiles stay on the grid -- removing the Phone button because READ_CONTACTS
     * was revoked would be the worse failure -- but they are marked, so the senior is not left
     * tapping a dead control and the caregiver can see what to repair.
     */
    val featuresNeedingRepair: Set<String> = emptySet(),
    /**
     * M-06: Premium features the device is not entitled to. Their tiles stay and work in their
     * degraded form; the padlock badge is what tells the family why.
     */
    val premiumLockedFeatures: Set<String> = emptySet(),
    val isSosEnabled: Boolean = false,
    val sosNumber: String? = null,
    val sosName: String? = null,
    val isExternalAppsEnabled: Boolean = false,
    val favoriteApps: List<AppDrawerItem> = emptyList(),
    val homeColumns: Int = 2
)

/**
 * Collaborators arrive through [HomeViewModel.Factory] instead of being pulled out of
 * `appInstance as? CalmaLauncherApp`. The old nullable cast meant every dependency was optional at
 * compile time and silently absent at runtime, so a wiring mistake degraded into a home screen
 * with no notifications rather than a failure anyone would notice.
 */
class HomeViewModel(
    private val appInstance: Application,
    val pinSecurityManager: IPinSecurityManager,
    private val volumeLockManager: VolumeLockManager,
    private val featureStateManager: IFeatureStateManager,
    private val installedAppsRepository: InstalledAppsRepository,
    private val networkStatusHelper: NetworkStatusHelper,
    val pendingActivityRepository: IPendingActivityRepository,
    private val pendingIncomingMessage: StateFlow<IncomingMessageAlert?>
) : AndroidViewModel(appInstance) {

    constructor(
        appInstance: Application,
        pinSecurityManager: IPinSecurityManager,
        volumeLockManager: VolumeLockManager,
        featureStateManager: IFeatureStateManager,
        installedAppsRepository: InstalledAppsRepository,
        networkStatusHelper: NetworkStatusHelper,
        smsRepository: SmsRepository,
        callLogRepository: CallLogRepository,
        pendingIncomingMessage: StateFlow<IncomingMessageAlert?>
    ) : this(
        appInstance = appInstance,
        pinSecurityManager = pinSecurityManager,
        volumeLockManager = volumeLockManager,
        featureStateManager = featureStateManager,
        installedAppsRepository = installedAppsRepository,
        networkStatusHelper = networkStatusHelper,
        pendingActivityRepository = ((appInstance as? AppContainerProvider)?.container
            ?: org.calmaphone.app.core.di.DefaultAppContainer(appInstance)).pendingActivityRepository,
        pendingIncomingMessage = pendingIncomingMessage
    )

    constructor(appInstance: Application) : this(
        appInstance = appInstance,
        pinSecurityManager = ((appInstance as? AppContainerProvider)?.container
            ?: org.calmaphone.app.core.di.DefaultAppContainer(appInstance)).pinSecurityManager,
        volumeLockManager = ((appInstance as? AppContainerProvider)?.container
            ?: org.calmaphone.app.core.di.DefaultAppContainer(appInstance)).volumeLockManager,
        featureStateManager = ((appInstance as? AppContainerProvider)?.container
            ?: org.calmaphone.app.core.di.DefaultAppContainer(appInstance)).featureStateManager,
        installedAppsRepository = ((appInstance as? AppContainerProvider)?.container
            ?: org.calmaphone.app.core.di.DefaultAppContainer(appInstance)).installedAppsRepository,
        networkStatusHelper = ((appInstance as? AppContainerProvider)?.container
            ?: org.calmaphone.app.core.di.DefaultAppContainer(appInstance)).networkStatusHelper,
        pendingActivityRepository = ((appInstance as? AppContainerProvider)?.container
            ?: org.calmaphone.app.core.di.DefaultAppContainer(appInstance)).pendingActivityRepository,
        pendingIncomingMessage = (appInstance as? CalmaLauncherApp)?.pendingIncomingMessage
            ?: MutableStateFlow(null)
    )

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    /** Conflated: a burst of triggers collapses into one recompute. */
    private val feedTriggers = kotlinx.coroutines.channels.Channel<Unit>(
        capacity = kotlinx.coroutines.channels.Channel.CONFLATED
    )

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_BATTERY_CHANGED) {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                        status == BatteryManager.BATTERY_STATUS_FULL

                val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 100
                val wasLow = _uiState.value.let { it.batteryPercentage in 1..20 && !it.isCharging }
                val isNowLow = pct in 1..20 && !isCharging
                _uiState.update { it.copy(batteryPercentage = pct, isCharging = isCharging) }
                // T-174: decoupled from pending activity refresh. Recompute feed only if low-battery state flips.
                if (wasLow != isNowLow) {
                    feedTriggers.trySend(Unit)
                }
            }
        }
    }

    init {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        ContextCompat.registerReceiver(appInstance, batteryReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

        updateClock()
        startNotificationFeedWorker()
        observePendingActivity()
        observeSystemSettings()
        observeNetworkState()
        observeSoundState()
        observeCalmaWaUnreads()
        observeIncomingMessages()
    }

    @Volatile
    private var is24HourFormat: Boolean = true

    private fun updateClock() {
        val now = Date()
        _uiState.update {
            it.copy(
                timeString = SeniorClock.formatTime(now, is24HourFormat),
                dateString = SeniorClock.formatDate(now)
            )
        }
    }

    /**
     * Called once a minute by the Home screen, which owns the ticker.
     *
     * The ViewModel used to register its own `ACTION_TIME_TICK` receiver, and that broadcast never
     * arrives -- the clock froze at the moment the process started and stayed there (see
     * [org.calmaphone.app.core.util.rememberMinuteTicker] for the measurement). Driving it from the
     * screen means one mechanism instead of two, and it is the screen that knows whether anybody is
     * looking: the ticker is bound to the lifecycle, so nothing wakes up behind a dark display.
     *
     * C-17's once-a-minute feed heartbeat rides on it, as it did on the tick counter before.
     */
    fun onMinuteTick() {
        updateClock()
        refreshPendingCounts()
    }

    private fun observePendingActivity() {
        viewModelScope.launch {
            pendingActivityRepository.pendingCounts.collect {
                feedTriggers.trySend(Unit)
            }
        }
    }

    private fun observeSystemSettings() {
        viewModelScope.launch {
            pinSecurityManager.is24HourFormat.collect { format24h ->
                is24HourFormat = format24h
                updateClock()
            }
        }

        viewModelScope.launch {
            org.calmaphone.app.features.calmawa.service.CalmaWaNotificationService.hasActiveCall.collect {
                refreshPendingCounts()
            }
        }

        viewModelScope.launch {
            org.calmaphone.app.features.calmawa.service.CalmaWaNotificationService.hasActiveCall.collect {
                refreshPendingCounts()
            }
        }

        val vlm = volumeLockManager
        viewModelScope.launch {
            combine(
                vlm.isSilentOrDndActive,
                vlm.temporarySilenceRemainingMinutes
            ) { isSilent, remaining ->
                Pair(isSilent, remaining)
            }.collect { (isSilent, remaining) ->
                _uiState.update {
                    it.copy(
                        isSilenceActive = isSilent || (remaining != null && remaining > 0),
                        silenceRemainingMinutes = remaining
                    )
                }
            }
        }

        val fsm = featureStateManager
        viewModelScope.launch {
            fsm.featureStatesFlow.collect { features ->
                val phone = features["feature_custom_phone"]?.isEnabled ?: true
                val sms = features["feature_custom_sms"]?.isEnabled
                    ?: org.calmaphone.app.core.policy.Distribution.SMS_FEATURE_SUPPORTED
                val camera = features["feature_custom_camera"]?.isEnabled ?: true
                val calmaWa = features["feature_calma_wa"]?.isEnabled ?: true
                val gallery = features["feature_custom_gallery"]?.isEnabled ?: true
                val contacts = features["feature_custom_contacts"]?.isEnabled == true
                val identity = features["feature_user_identity"]?.isEnabled == true
                val map = features["feature_calma_map"]?.isEnabled == true

                // X-05: the grid used to read isEnabled alone and ignore isGated, so a feature
                // whose permission had been revoked -- by the user, or by Android's own auto-reset
                // after 90 days -- rendered as a healthy tile. FeatureState already computes
                // isFullyActive = isEnabled && !isGated && !blockedByConstraint; what was missing
                // was anyone looking at it.
                val needingRepair = features.values
                    .filter { it.isEnabled && !it.isFullyActive }
                    .map { it.featureId }
                    .toSet()
                val premiumLocked = features.values
                    .filter { it.isEnabled && it.isPremiumLocked }
                    .map { it.featureId }
                    .toSet()

                val isSafe = (appInstance as? CalmaLauncherApp)?.isSafeMode == true
                _uiState.update {
                    if (isSafe) {
                        it.copy(
                            featuresNeedingRepair = emptySet(),
                            premiumLockedFeatures = emptySet(),
                            isPhoneEnabled = true,
                            isSmsEnabled = false,
                            isCameraEnabled = false,
                            isCalmaWaEnabled = false,
                            isGalleryEnabled = false,
                            isContactsAppEnabled = false,
                            isUserIdentityEnabled = false,
                            isCalmaMapEnabled = false
                        )
                    } else {
                        it.copy(
                            featuresNeedingRepair = needingRepair,
                            premiumLockedFeatures = premiumLocked,
                            isPhoneEnabled = phone,
                            isSmsEnabled = sms,
                            isCameraEnabled = camera,
                            isCalmaWaEnabled = calmaWa,
                            isGalleryEnabled = gallery,
                            isContactsAppEnabled = contacts,
                            isUserIdentityEnabled = identity,
                            isCalmaMapEnabled = map
                        )
                    }
                }
            }
        }

        viewModelScope.launch {
            pinSecurityManager.homeColumns.collect { cols ->
                val isSafe = (appInstance as? CalmaLauncherApp)?.isSafeMode == true
                _uiState.update { it.copy(homeColumns = if (isSafe) 2 else cols) }
            }
        }

        viewModelScope.launch {
            // L-03: the Home status bar rendered the temporary-silence button unconditionally,
            // so TEMP_SILENCE_BUTTON_ENABLED was read by nothing but the admin screen's own
            // label -- which promises "Activado / Desactivado en la pantalla de Inicio". A
            // caregiver who turned it off still had a senior able to silence the phone for two
            // hours, which is the zero-isolation tenet failing on a switch that claims otherwise.
            pinSecurityManager.isTemporarySilenceButtonEnabled.collect { enabled ->
                val isSafe = (appInstance as? CalmaLauncherApp)?.isSafeMode == true
                _uiState.update { it.copy(isSilenceButtonEnabled = if (isSafe) false else enabled) }
            }
        }

        viewModelScope.launch {
            pinSecurityManager.isExternalAppsEnabled.collect { externalEnabled ->
                val isSafe = (appInstance as? CalmaLauncherApp)?.isSafeMode == true
                _uiState.update { it.copy(isExternalAppsEnabled = if (isSafe) false else externalEnabled) }
            }
        }

        viewModelScope.launch {
            combine(
                pinSecurityManager.favoriteApps,
                pinSecurityManager.visibleApps,
                pinSecurityManager.isExternalAppsEnabled
            ) { favorites, visible, enabled ->
                Triple(favorites, visible, enabled)
            }.collect { (favorites, visible, enabled) ->
                if (!enabled || favorites.isEmpty()) {
                    _uiState.update { it.copy(favoriteApps = emptyList()) }
                } else {
                    val visibleFavorites = favorites.filter { it in visible }
                    // C-33: resolve only the favourites shown here, not every installed app.
                    // The full scan decodes an icon per installed package; the Home favourites row
                    // was blocking on all of them to display at most a handful.
                    val installed = withContext(Dispatchers.IO) {
                        catchSuspendNonCancellation(TAG, "Failed to resolve favorite apps") {
                            installedAppsRepository.getAppsFor(visibleFavorites.toSet())
                        } ?: emptyList()
                    }
                    val byPkg = installed.associateBy { it.packageName }
                    val favItems = visibleFavorites.mapNotNull { byPkg[it] }
                    _uiState.update { it.copy(favoriteApps = favItems) }
                }
            }
        }
    }

    private fun observeNetworkState() {
        viewModelScope.launch {
            // U-13: the SOS tile was dead state -- isSosEnabled and sosNumber were never written,
            // so it never rendered at all, and the assistant's SOS fell back to calling whatever
            // contact happened to be first in the address book.
            //
            // Deliberately NOT a new SOS_NUMBER setting, as the finding proposed: the caregiver
            // already configures emergency contacts in the identity screen, and a second place to
            // type the same number is a trap -- fill one, and the other silently stays empty. SOS
            // calls the first emergency contact, and appears only when there is one.
            //
            // T-306: the caregiver can also switch the button off; SosPolicy is the one rule shared
            // with the drawer, the admin slot counter and the padlock.
            combine(
                pinSecurityManager.isSosButtonEnabled,
                pinSecurityManager.userIdentityContactsJson
            ) { enabled, json -> SosPolicy.targetFromJson(enabled, json) }.collect { first ->
                _uiState.update {
                    it.copy(
                        isSosEnabled = first != null,
                        sosNumber = first?.phoneNumber,
                        sosName = first?.name?.trim()?.ifBlank { null }
                    )
                }
            }
        }
        val nsh = networkStatusHelper
        viewModelScope.launch {
            nsh.isWifiConnected.collect { connected ->
                _uiState.update { it.copy(isWifiConnected = connected) }
            }
        }
        viewModelScope.launch {
            nsh.wifiSignalLevel.collect { level ->
                _uiState.update { it.copy(wifiSignalLevel = level) }
            }
        }
        viewModelScope.launch {
            // U-07: NetworkStatusHelper has published this all along and nothing collected it, so
            // HomeUiState kept its default of 4 and the status bar showed full signal bars forever
            // -- including in a dead spot, where the senior needs to know the phone cannot call out.
            nsh.cellularSignalLevel.collect { level ->
                _uiState.update { it.copy(cellularSignalLevel = level) }
            }
        }
        viewModelScope.launch {
            nsh.hasCellularVoiceCoverage.collect { coverage ->
                _uiState.update { it.copy(hasCellularCoverage = coverage) }
                refreshPendingCounts()
            }
        }
        viewModelScope.launch {
            // K-05: airplane mode used to arrive as plain "no coverage", indistinguishable from a
            // basement, and produced no message at all.
            nsh.isAirplaneModeOn.collect { on ->
                _uiState.update { it.copy(isAirplaneModeOn = on) }
                refreshPendingCounts()
            }
        }
        viewModelScope.launch {
            nsh.isSimReady.collect { ready ->
                _uiState.update { it.copy(isSimReady = ready) }
                refreshPendingCounts()
            }
        }
        viewModelScope.launch {
            nsh.isWifiCallingActive.collect { active ->
                _uiState.update { it.copy(isWifiCallingActive = active) }
                refreshPendingCounts()
            }
        }
    }

    private fun observeSoundState() {
        val vlm = volumeLockManager
        viewModelScope.launch {
            vlm.soundState.collect { soundState ->
                _uiState.update { it.copy(soundState = soundState) }
                // N-04: through the trigger, like every other source. Calling recompute directly
                // ran a second pass concurrently with the worker's, each doing its own
                // ContentResolver queries and each writing the whole list -- the last-writer-wins
                // race C-17 removed, reintroduced by two collectors that kept the direct call.
                refreshPendingCounts()
            }
        }
    }

    private fun observeCalmaWaUnreads() {
        viewModelScope.launch {
            CalmaWaNotificationService.unreadCounts.collect {
                refreshPendingCounts()
            }
        }
    }

    private fun observeIncomingMessages() {
        val pim = pendingIncomingMessage
        viewModelScope.launch {
            pim.filterNotNull().collect {
                refreshPendingCounts()
            }
        }
    }

    /**
     * C-17: every trigger used to launch its OWN coroutine, so a battery broadcast, an SMS arriving
     * and a content-observer tick could recompute the feed concurrently, each doing its own
     * ContentResolver queries and each writing the whole list. Last writer won, so a slower pass
     * that started before a new alert existed could land afterwards and erase it -- a missed-call
     * or unread-message card vanishing from the senior's Home screen with nothing to bring it back
     * until the next trigger.
     *
     * Triggers are now coalesced through a conflated channel and served by ONE collector, so
     * recomputes are strictly serialised and a burst costs a single pass.
     */
    fun refreshPendingCounts() {
        pendingActivityRepository.refresh()
        feedTriggers.trySend(Unit)
    }

    private fun startNotificationFeedWorker() {
        viewModelScope.launch(Dispatchers.IO) {
            for (trigger in feedTriggers) {
                runSuspendCatchingNonCancellation(TAG, "Error refreshing notifications") {
                    recomputeNotificationFeed()
                }
            }
        }
    }

    /** Runs on the single feed worker; must not launch a coroutine of its own. */
    private suspend fun recomputeNotificationFeed() {
        run {
            val feed = mutableListOf<HomeNotificationItem>()

            val isSafe = (appInstance as? CalmaLauncherApp)?.isSafeMode == true
            if (isSafe) {
                feed.add(HomeNotificationItem.SafeModeAlert)
            } else {
                // T-135 / RB-13: check listener rebind if enabled-but-disconnected > 30s
                org.calmaphone.app.core.notifications.GlobalNotificationListenerService.checkAndRequestRebind(appInstance)

                // WA-02 / T-182: no listener-driven WA UI when feature is disabled, premium-locked, or degraded
                val calmaWaState = featureStateManager.getFeatureState(org.calmaphone.app.core.policy.HomeTiles.FeatureIds.CALMA_WA)
                val isCalmaWaActive = calmaWaState.isEnabled && !calmaWaState.isPremiumLocked && !calmaWaState.isDegraded

                // 0. Active WhatsApp call (Top Priority)
                if (isCalmaWaActive && CalmaWaNotificationService.hasActiveCall.value) {
                    feed.add(HomeNotificationItem.ActiveWhatsAppCall())
                }

                // T-135 / RB-14 / RB-13: Capability alerts (HOME role, dialer role, notification listener)
                if (!org.calmaphone.app.core.policy.SystemStateProbe.isDefaultHome(appInstance)) {
                    feed.add(HomeNotificationItem.CapabilityAlert(HomeNotificationItem.CapabilityLossType.HOME_ROLE))
                }
                val store = (appInstance as? AppContainerProvider)?.container?.settingsStore
                val isDialerExpected = store?.now(SettingsCatalog.INCALL_DIALER_ENABLED) == true
                if (isDialerExpected && !org.calmaphone.app.core.telephony.CalmaInCallService.isDefaultDialer(appInstance)) {
                    feed.add(HomeNotificationItem.CapabilityAlert(HomeNotificationItem.CapabilityLossType.DIALER_ROLE))
                }
                if (org.calmaphone.app.core.notifications.GlobalNotificationListenerService.isDisconnectedAlertActive(appInstance)) {
                    feed.add(HomeNotificationItem.CapabilityAlert(HomeNotificationItem.CapabilityLossType.NOTIFICATION_LISTENER))
                }

                // 1. WhatsApp unread messages
                if (isCalmaWaActive) {
                    val waUnreadMap = CalmaWaNotificationService.unreadCounts.value
                    val totalWaUnreads = waUnreadMap.values.sum()
                    if (totalWaUnreads > 0) {
                        val senders = waUnreadMap.keys.take(2).joinToString(", ")
                        feed.add(
                            HomeNotificationItem.UnreadMessages(
                                totalCount = totalWaUnreads,
                                sendersSummary = senders.ifEmpty { "WhatsApp" },
                                isWhatsApp = true,
                                singleSender = waUnreadMap.keys.singleOrNull()
                            )
                        )
                    }
                }

                // 2. Unread SMS messages
                val pending = pendingActivityRepository.pendingCounts.value
                val unreadSms = pending.unreadSmsList
                if (unreadSms.isNotEmpty()) {
                    val senders = smsSendersSummary(unreadSms)
                    feed.add(
                        HomeNotificationItem.UnreadMessages(
                            totalCount = pending.unreadSms,
                            sendersSummary = senders.ifEmpty { "SMS" },
                            isWhatsApp = false
                        )
                    )
                }
            }

            // 3. Missed calls
            val pending = pendingActivityRepository.pendingCounts.value
            val missed = pending.recentMissedCalls
            if (missed.isNotEmpty()) {
                val topMissed = missed.first()
                val caller = topMissed.contactName.ifEmpty { topMissed.number }
                val timeAgo = formatTimeAgo(topMissed.timestamp)
                feed.add(
                    HomeNotificationItem.MissedCalls(
                        totalCount = pending.missedCalls,
                        callerSummary = caller,
                        timeAgo = timeAgo
                    )
                )
            }

            // 4. Low battery alert (< 20% and not charging)
            val currentState = _uiState.value
            if (currentState.batteryPercentage in 1..20 && !currentState.isCharging) {
                feed.add(HomeNotificationItem.LowBatteryAlert(currentState.batteryPercentage))
            }

            // 5. K-05: unreachable, for a reason somebody can act on.
            //
            // This supersedes the plain silence card, because silence is one of the ways to be
            // unreachable and the policy already ranks them. One card at a time on purpose: the
            // person reading it may not remember the previous line, so a list of faults is worse
            // than the single sentence that leads to action.
            val problem = org.calmaphone.app.core.policy.ReachabilityPolicy.mostUrgent(
                airplaneModeOn = currentState.isAirplaneModeOn,
                soundState = currentState.soundState,
                simReady = currentState.isSimReady,
                hasVoiceCoverage = currentState.hasCellularCoverage,
                wifiCallingActive = currentState.isWifiCallingActive
            )
            if (problem != null &&
                org.calmaphone.app.core.policy.ReachabilityPolicy.deservesSeniorAttention(problem)
            ) {
                // S-06: first, not last. It is the card that says nobody can reach the senior,
                // and with three or more cards the last one sat below the visible feed.
                feed.add(0, HomeNotificationItem.UnreachableAlert(problem))
            }

            _uiState.update { it.copy(notificationFeed = feed) }
        }
    }

    /**
     * L-07: the platform says how long ago something happened, in the device's language.
     *
     * The hand-written version said "ahora", "hace N min", "hace N h" and then "ayer" for
     * everything older, so a missed call from last week was reported as yesterday.
     */
    private fun formatTimeAgo(timestamp: Long): String =
        SeniorClock.formatTimeAgo(appInstance, timestamp).toString()

    override fun onCleared() {
        super.onCleared()
        android.util.Log.i(TAG, "HomeViewModel cleared (instance $this)")
        try {
            appInstance.unregisterReceiver(batteryReceiver)
        } catch (e: Exception) {
            android.util.Log.d(TAG, "Battery receiver already unregistered", e)
        }
    }

    companion object {
        private const val TAG = "HomeViewModel"

        /**
         * Up to two senders of [unread], newest first, by contact name as the lock screen shows
         * them; the raw number only for senders not in the address book.
         */
        internal fun smsSendersSummary(unread: List<org.calmaphone.app.core.data.model.SimpleSms>): String =
            unread.distinctBy { it.address }.take(2)
                .joinToString(", ") { it.senderName.ifBlank { it.address } }

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as Application
                val container = (app as? AppContainerProvider)?.container
                    ?: org.calmaphone.app.core.di.DefaultAppContainer(app)
                HomeViewModel(
                    appInstance = app,
                    pinSecurityManager = container.pinSecurityManager,
                    volumeLockManager = container.volumeLockManager,
                    featureStateManager = container.featureStateManager,
                    installedAppsRepository = container.installedAppsRepository,
                    networkStatusHelper = container.networkStatusHelper,
                    pendingActivityRepository = container.pendingActivityRepository,
                    pendingIncomingMessage = (app as? CalmaLauncherApp)?.pendingIncomingMessage
                        ?: MutableStateFlow(null)
                )
            }
        }
    }
}
