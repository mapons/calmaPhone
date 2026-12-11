package org.calmaphone.app.features.home

import android.content.Intent
import android.provider.CallLog
import android.provider.Telephony
import org.calmaphone.app.core.designsystem.SeniorBannerStyle
import org.calmaphone.app.core.designsystem.showSeniorBanner
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.features.calmawa.di.CalmaWaContainer
import org.calmaphone.app.R
import org.calmaphone.app.core.util.rememberMinuteTicker
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.designsystem.SeniorDialog
import org.calmaphone.app.core.designsystem.SeniorDialogOption
import org.calmaphone.app.core.designsystem.SeniorOptionsDialog
import org.calmaphone.app.core.designsystem.scrollIndicatorColumn
import org.calmaphone.app.core.policy.SoundState
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.features.home.components.HomeActionGrid
import org.calmaphone.app.features.home.components.HomeNotificationFeed
import org.calmaphone.app.features.home.components.HomeStatusBar

/**
 * Status header plus one notification card with its padding. On a 320 dp-wide screen both can
 * wrap: the date to a second line (~125 dp header) and the card's detail line (~120 dp card).
 */
private val HEADER_AND_ONE_FEED_CARD = 260.dp

@Composable
fun HomeScreen(
    onNavigateToMessages: () -> Unit,
    onNavigateToAdminPin: () -> Unit,
    onNavigateToPhone: () -> Unit = {},
    onNavigateToCamera: () -> Unit = {},
    onNavigateToGallery: () -> Unit = {},
    onNavigateToContacts: () -> Unit = {},
    onNavigateToIdentity: () -> Unit = {},
    onNavigateToMap: () -> Unit = {},
    onNavigateToAppDrawer: () -> Unit = {},
    onNavigateToPhoneHistory: () -> Unit = {},
    onNavigateToCalmaWa: () -> Unit = {},
    /** T-213 R-03: open one specific WhatsApp chat; falls back to [onNavigateToCalmaWa]. */
    onOpenCalmaWaChat: (String) -> Unit = { onNavigateToCalmaWa() },
    viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory)
) {
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val calmaWaContainer = remember(context) { CalmaWaContainer.getInstance(context) }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    // The clock, and C-17's once-a-minute feed refresh, both hang off this.
    val lastMinuteTick = rememberMinuteTicker()
    LaunchedEffect(lastMinuteTick) { viewModel.onMinuteTick() }

    var showSilenceDialog by remember { mutableStateOf(false) }
    var showCancelSilenceDialog by remember { mutableStateOf(false) }
    var blockedAppLabelDuringCall by remember { mutableStateOf<String?>(null) }
    // S-01: title and message of the "ask your family" dialog, shown when the phone cannot be
    // silenced or its sound cannot be restored. Never Android's settings: a senior must not be
    // sent there alone.
    var soundHelpDialog by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var showWaHangupConfirm by remember { mutableStateOf(false) }

    BackHandler(enabled = true) {
        if (soundHelpDialog != null) {
            soundHelpDialog = null
        } else if (showWaHangupConfirm) {
            showWaHangupConfirm = false
        } else if (showSilenceDialog) {
            showSilenceDialog = false
        } else if (showCancelSilenceDialog) {
            showCancelSilenceDialog = false
        }
    }

    LaunchedEffect(Unit) {
        viewModel.refreshPendingCounts()
    }

    // T-135: Periodic check on Home resume (roles held, listener binding rebind/alerts)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPendingCounts()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
    ) {
        // C-07: hand the action grid a ceiling. Inside a Column a non-weighted child is measured
        // with unbounded height, so the grid could lay its surplus rows out past the bottom of the
        // screen -- and the row that fell off was row 0, the one holding the Phone tile. Bounded,
        // the grid shrinks its rows to fit instead of overflowing. The fraction leaves room for the
        // status header above it and the notification feed between them.
        //
        // T-214 (P-10): on a short screen (640 dp) that room was ~70 dp, less than one feed card,
        // and a missed-call card rendered with its number line 6 px tall. With cards to show, the
        // grid also leaves the header plus one whole card.
        val maxGridHeight = if (uiState.notificationFeed.isEmpty()) {
            maxHeight * 0.72f
        } else {
            minOf(maxHeight * 0.72f, maxHeight - HEADER_AND_ONE_FEED_CARD)
        }

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // 1. Top Section: Status indicators (Wi-Fi, coverage, battery), Settings gear (46x46dp),
            //    Silence button (46x46dp, replaces power button), and elevated Clock/Date.
            HomeStatusBar(
                batteryPercentage = uiState.batteryPercentage,
                isCharging = uiState.isCharging,
                isWifiConnected = uiState.isWifiConnected,
                hasCellularCoverage = uiState.hasCellularCoverage,
                cellularSignalLevel = uiState.cellularSignalLevel,
                timeString = uiState.timeString,
                dateString = uiState.dateString,
                isSilenceActive = uiState.isSilenceActive,
                silenceRemainingMinutes = uiState.silenceRemainingMinutes,
                showSilenceButton = uiState.isSilenceButtonEnabled,
                onNavigateToAdmin = onNavigateToAdminPin,
                onSilenceClick = {
                    if (uiState.isSilenceActive) {
                        showCancelSilenceDialog = true
                    } else {
                        showSilenceDialog = true
                    }
                }
            )

            // 2. Middle Section: Multifunctional Notification Feed Cards (takes flexible middle space)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                // T-213 R-02: the card stack can overflow this box. A top-anchored scroll with a
                // visible indicator replaces the centered one, whose leftover centering made the
                // last card float under a black gap and gave no cue that more cards exist.
                val feedScrollState = rememberScrollState()
                Column(
                    modifier = Modifier
                        .scrollIndicatorColumn(feedScrollState)
                        .verticalScroll(feedScrollState),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    HomeNotificationFeed(
                        notificationItems = uiState.notificationFeed,
                        onMessagesClick = onNavigateToMessages,
                        onWhatsAppClick = { sender ->
                            if (sender != null) onOpenCalmaWaChat(sender) else onNavigateToCalmaWa()
                        },
                        onMissedCallClick = onNavigateToPhoneHistory,
                        onSoundAlertClick = {
                            container.volumeLockManager.enforceVolume()
                            val state = container.volumeLockManager.soundState.value
                            if (state == SoundState.NORMAL) {
                                context.showSeniorBanner(R.string.sound_restored, style = SeniorBannerStyle.Success)
                            } else if (state == SoundState.UNRECOVERABLE_SILENCE) {
                                soundHelpDialog = R.string.sound_restore_failed_title to R.string.sound_restore_failed
                            }
                        },
                        onHangUpWhatsAppCall = {
                            // B-01: a tap anywhere on the card used to end the call at once.
                            showWaHangupConfirm = true
                        }
                    )
                }
            }

            // 3. Bottom Section: Action & App Grid
            //    Anchored to the bottom, fills from right-to-left and bottom-to-top.
            //    Position 0 (bottom-right) is always Phone. Supports 2 or 3 columns.
            HomeActionGrid(
                modifier = Modifier.heightIn(max = maxGridHeight),
                columns = uiState.homeColumns,
                isCalmaWaEnabled = uiState.isCalmaWaEnabled,
                isSmsEnabled = uiState.isSmsEnabled,
                isPhoneEnabled = uiState.isPhoneEnabled,
                isCameraEnabled = uiState.isCameraEnabled,
                isGalleryEnabled = uiState.isGalleryEnabled,
                isContactsEnabled = uiState.isContactsAppEnabled,
                isIdentityEnabled = uiState.isUserIdentityEnabled,
                isMapEnabled = uiState.isCalmaMapEnabled,
                isSosEnabled = uiState.isSosEnabled,
                sosName = uiState.sosName,
                isExternalAppsEnabled = uiState.isExternalAppsEnabled,
                featuresNeedingRepair = uiState.featuresNeedingRepair,
                premiumLockedFeatures = uiState.premiumLockedFeatures,
                unreadMessageCount = uiState.notificationFeed
                    .filterIsInstance<HomeNotificationItem.UnreadMessages>()
                    .firstOrNull { !it.isWhatsApp }?.totalCount ?: 0,
                favoriteApps = uiState.favoriteApps,
                onWhatsAppClick = onNavigateToCalmaWa,
                onMessagesClick = onNavigateToMessages,
                onAppsClick = onNavigateToAppDrawer,
                onPhoneClick = onNavigateToPhone,
                onCameraClick = onNavigateToCamera,
                onGalleryClick = onNavigateToGallery,
                onContactsClick = onNavigateToContacts,
                onIdentityClick = onNavigateToIdentity,
                onMapClick = onNavigateToMap,
                onOpenExternalApp = { appItem ->
                    val isCallActive = container.telephonyCallManager.nativeCallActive.value ||
                        container.telephonyCallManager.callStateFlow.value != null
                    val blockedDuringCall = org.calmaphone.app.core.policy.CallGuardPolicy.isAppBlockedDuringCall(
                        packageName = appItem.packageName,
                        isCallActive = isCallActive,
                        antiScamEnabled = container.pinSecurityManager.antiScamWarningEnabledNow(),
                        guardedPackages = container.pinSecurityManager.sensitiveAppsCallGuardNow()
                    )
                    if (blockedDuringCall) {
                        blockedAppLabelDuringCall = appItem.label
                    } else {
                        try {
                            val launchIntent = context.packageManager.getLaunchIntentForPackage(appItem.packageName)
                            if (launchIntent != null) {
                                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(launchIntent)
                            }
                        } catch (e: Exception) {
                            android.util.Log.e("HomeScreen", "Error opening external app ${appItem.packageName}", e)
                            context.showSeniorBanner(
                                context.getString(R.string.error_opening_app, appItem.label),
                                style = SeniorBannerStyle.Error
                            )
                        }
                    }
                },
                onSosClick = {
                    val sosNum = uiState.sosNumber
                    if (!sosNum.isNullOrBlank()) {
                        // B-11: the hardened call path (TelecomManager, emergency numbers, then the
                        // dialer as a fallback) instead of a raw ACTION_CALL that failed outright
                        // whenever CALL_PHONE was missing.
                        val placed = org.calmaphone.app.core.telephony.CallHelper.placeCall(context, sosNum)
                        if (!placed) {
                            android.util.Log.e("HomeScreen", "Could not start the SOS call")
                            context.showSeniorBanner(R.string.error_starting_sos, style = SeniorBannerStyle.Error)
                        }
                    }
                }
            )

            Spacer(modifier = Modifier.height(4.dp))
        }

        // L-04: the two questions Home asks are now SeniorDialogs.
        //
        // They were Material AlertDialogs with 13-15sp text and 44-48dp buttons, on a screen where
        // every other control is a 64dp raised button -- and they appear at the exact moment the
        // app needs a decision from someone who may already be confused about why the phone went
        // quiet. The copy also lived in the Kotlin, in Spanish, so neither question could be
        // translated.
        if (showCancelSilenceDialog) {
            SeniorDialog(
                title = stringResource(R.string.home_silence_restore_title),
                message = stringResource(
                    R.string.home_silence_restore_message,
                    uiState.silenceRemainingMinutes ?: 0
                ),
                confirmLabel = stringResource(R.string.home_silence_restore_confirm),
                confirmStyle = Button3DStyle.Success,
                dismissLabel = stringResource(R.string.common_cancel),
                onConfirm = {
                    container.volumeLockManager.cancelTemporarySilence()
                    showCancelSilenceDialog = false
                },
                onDismiss = { showCancelSilenceDialog = false }
            )
        }

        if (showWaHangupConfirm) {
            SeniorDialog(
                title = stringResource(R.string.feed_wa_call_confirm_title),
                message = stringResource(R.string.feed_wa_call_confirm_message),
                confirmLabel = stringResource(R.string.call_hangup),
                confirmStyle = Button3DStyle.Danger,
                dismissLabel = stringResource(R.string.common_cancel),
                onConfirm = {
                    calmaWaContainer.callAutoHangupManager.attemptHangUp()
                    showWaHangupConfirm = false
                },
                onDismiss = { showWaHangupConfirm = false }
            )
        }

        soundHelpDialog?.let { (titleRes, messageRes) ->
            SeniorDialog(
                title = stringResource(titleRes),
                message = stringResource(messageRes),
                confirmLabel = stringResource(R.string.common_understood),
                onConfirm = { soundHelpDialog = null },
                onDismiss = { soundHelpDialog = null }
            )
        }

        blockedAppLabelDuringCall?.let { blockedLabel ->
            SeniorDialog(
                title = stringResource(R.string.call_guard_blocked_title),
                message = stringResource(R.string.call_guard_blocked_body, blockedLabel),
                confirmLabel = stringResource(R.string.common_understood),
                onConfirm = { blockedAppLabelDuringCall = null },
                onDismiss = { blockedAppLabelDuringCall = null }
            )
        }

        if (showSilenceDialog) {
            val durations = listOf(
                15 to stringResource(R.string.home_silence_minutes, 15),
                30 to stringResource(R.string.home_silence_minutes, 30),
                60 to stringResource(R.string.home_silence_one_hour),
                120 to stringResource(R.string.home_silence_two_hours)
            )
            SeniorOptionsDialog(
                title = stringResource(R.string.home_silence_title),
                message = stringResource(R.string.home_silence_message),
                options = durations.map { duration ->
                    SeniorDialogOption(label = duration.second, style = Button3DStyle.Warning) {
                        val success = container.volumeLockManager.silenceTemporarily(duration.first)
                        if (!success && !container.volumeLockManager.isDndAccessGranted()) {
                            soundHelpDialog = R.string.sound_silence_unavailable_title to R.string.sound_silence_unavailable_message
                        }
                        showSilenceDialog = false
                    }
                },
                dismissLabel = stringResource(R.string.common_cancel),
                onDismiss = { showSilenceDialog = false }
            )
        }
    }
}
