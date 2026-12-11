package org.calmaphone.app.features.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.calmaphone.app.BuildConfig
import org.calmaphone.app.R
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.core.policy.Distribution
import org.calmaphone.app.core.policy.HomeLayout
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.features.activation.IntegratedAppActivationFlow
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.features.settings.emergency.AdminEmergencySubmenu
import org.calmaphone.app.features.settings.emergency.AdminEmergencyTexts
import org.calmaphone.app.features.settings.main.AdminMainMenu
import org.calmaphone.app.features.settings.main.AdminSettingsHeader
import org.calmaphone.app.features.settings.media.AdminCameraPhotosSubmenu
import org.calmaphone.app.features.settings.media.AdminCameraPhotosTexts
import org.calmaphone.app.features.settings.messaging.AdminMessagingSubmenu
import org.calmaphone.app.features.settings.messaging.AdminMessagingTexts
import org.calmaphone.app.features.settings.phone.AdminPhoneSubmenu
import org.calmaphone.app.features.settings.phone.AdminPhoneTexts
import kotlinx.coroutines.launch

/**
 * Every admin screen, the title its header shows, and where Back goes from it (T-314).
 *
 * The menu is organised by caregiver task and every setting lives in exactly one screen. The
 * notification filter is reached only from Seguridad, so Back from it returns there; every other
 * submenu is a child of the main menu, and Back on the main menu leaves the admin screen.
 */
enum class AdminSubmenu(@StringRes val titleRes: Int) {
    MAIN(R.string.admin_submenu_main),
    PHONE(AdminPhoneTexts.TITLE_RES),
    EMERGENCY(AdminEmergencyTexts.TITLE_RES),
    MESSAGING(AdminMessagingTexts.TITLE_RES),
    CAMERA_PHOTOS(AdminCameraPhotosTexts.TITLE_RES),
    APPS(R.string.admin_submenu_apps),
    SOUND(R.string.admin_submenu_sound),
    DISPLAY(R.string.admin_submenu_display),
    SECURITY(R.string.admin_submenu_security),
    NOTIFICATION_FILTER(R.string.admin_notification_filter_title),
    SENSORS(R.string.admin_submenu_sensors),
    UPDATES(R.string.admin_submenu_updates),
    PREMIUM(R.string.admin_submenu_premium);

    /** The screen Back returns to, or `null` on the main menu (Back leaves the admin screen). */
    val parent: AdminSubmenu?
        get() = when (this) {
            MAIN -> null
            NOTIFICATION_FILTER -> SECURITY
            else -> MAIN
        }
}

/**
 * Top-level admin/caregiver settings screen.
 * Acts as a navigation controller switching between submenus.
 *
 * [premiumEnabled] defaults to the build switch; tests pass both values.
 */
@Composable
fun AdminSettingsScreen(
    onNavigateToAppDrawer: () -> Unit,
    onNavigateToSensorTest: () -> Unit,
    onNavigateToPermissions: () -> Unit,
    onNavigateBack: () -> Unit = {},
    premiumEnabled: Boolean = Distribution.PREMIUM_ENABLED
) {
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val kioskManager = container.devicePolicyController
    val pinManager = container.pinSecurityManager
    val sensorService = container.wakeSensorService
    val volumeLockManager = container.volumeLockManager
    val kioskCoordinator = container.kioskCoordinator
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var currentSubmenu by rememberSaveable { mutableStateOf(AdminSubmenu.MAIN) }

    // Hardware Back button/gesture returns to the parent screen (the main menu, or Seguridad from
    // the notification filter); on the main menu it calls onNavigateBack to exit to Home.
    BackHandler(enabled = true) {
        val parent = currentSubmenu.parent
        if (parent != null) {
            currentSubmenu = parent
        } else {
            onNavigateBack()
        }
    }

    val is24HourFormat by pinManager.is24HourFormat.collectAsState(initial = true)
    val isDarkTheme by pinManager.isDarkTheme.collectAsState(initial = SettingsCatalog.DARK_THEME.defaultValue)

    val waveToWakeState by pinManager.isWaveToWakeEnabled.collectAsState(initial = sensorService.isWaveToWakeEnabled)
    var liftToWakeState by remember { mutableStateOf(sensorService.isLiftToWakeEnabled) }
    val pocketProtectionState by pinManager.isPocketProtectionEnabled.collectAsState(initial = sensorService.isPocketProtectionEnabled)

    val stateManager = container.featureStateManager
    val featureStates by stateManager.featureStatesFlow.collectAsState()

    val setupSnapshot by rememberSetupStatus()
    val allPermissionsGranted = setupSnapshot.allRequiredGranted
    var isDeviceOwner by remember { mutableStateOf(kioskManager.isDeviceOwner()) }
    var activeActivationFlowFeatureId by remember { mutableStateOf<String?>(null) }

    val isPinningEnabled by pinManager.isPinningEnabled.collectAsState(initial = false)
    val isExternalAppsEnabled by pinManager.isExternalAppsEnabled.collectAsState(initial = false)
    val isKioskEnabled by pinManager.isKioskEnabled.collectAsState(initial = true)

    fun ensureScreenPinningActiveIfNeeded() {
        (context as? android.app.Activity)?.let { activity ->
            kioskCoordinator.reArmScreenPinningIfNeeded(activity)
        }
    }

    LaunchedEffect(isPinningEnabled, isExternalAppsEnabled, isKioskEnabled, isDeviceOwner) {
        ensureScreenPinningActiveIfNeeded()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isDeviceOwner = kioskManager.isDeviceOwner()
                stateManager.refreshSystemPermissions()
                ensureScreenPinningActiveIfNeeded()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(featureStates, currentSubmenu) {
        if (currentSubmenu == AdminSubmenu.MAIN) {
            stateManager.refreshSystemPermissions()
        }
    }

    val currentVersionName = BuildConfig.VERSION_NAME
    val currentVersionCode = BuildConfig.VERSION_CODE

    val homeColumns by pinManager.homeColumns.collectAsState(initial = HomeLayout.DEFAULT_COLUMNS)
    val isQrProvisioned by pinManager.isQrProvisioned.collectAsState(initial = false)
    val isAutoBrightness by pinManager.isAutoBrightness.collectAsState(initial = true)
    val brightnessLevel by pinManager.screenBrightnessLevel.collectAsState(initial = 0.85f)

    val requestActivationFlow: (String) -> Unit = { activeActivationFlowFeatureId = it }

    if (activeActivationFlowFeatureId != null) {
        IntegratedAppActivationFlow(
            featureId = activeActivationFlowFeatureId!!,
            onDismiss = { activeActivationFlowFeatureId = null },
            onActivated = { activeActivationFlowFeatureId = null }
        )
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(AppBackground)
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            AdminSettingsHeader(
                currentSubmenu = currentSubmenu,
                versionName = currentVersionName,
                versionCode = currentVersionCode
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Content for the active submenu
            when (currentSubmenu) {
                AdminSubmenu.MAIN -> {
                    AdminMainMenu(
                        allPermissionsGranted = allPermissionsGranted,
                        isDeviceOwner = isDeviceOwner,
                        onNavigateToSubmenu = { currentSubmenu = it },
                        onNavigateToPermissions = onNavigateToPermissions,
                        premiumEnabled = premiumEnabled
                    )
                }
                AdminSubmenu.PHONE -> {
                    AdminPhoneSubmenu(onRequestActivationFlow = requestActivationFlow)
                }
                AdminSubmenu.EMERGENCY -> {
                    AdminEmergencySubmenu(onRequestActivationFlow = requestActivationFlow)
                }
                AdminSubmenu.MESSAGING -> {
                    AdminMessagingSubmenu(onRequestActivationFlow = requestActivationFlow)
                }
                AdminSubmenu.CAMERA_PHOTOS -> {
                    AdminCameraPhotosSubmenu(onRequestActivationFlow = requestActivationFlow)
                }
                AdminSubmenu.APPS -> {
                    AdminAppsSubmenu(
                        pinManager = pinManager,
                        onRequestActivationFlow = requestActivationFlow
                    )
                }
                AdminSubmenu.SOUND -> {
                    AdminSoundSubmenu(
                        volumeLockManager = volumeLockManager,
                        pinManager = pinManager,
                        isDeviceOwner = isDeviceOwner,
                        onRequestActivationFlow = requestActivationFlow
                    )
                }
                AdminSubmenu.DISPLAY -> {
                    AdminDisplaySubmenu(
                        is24HourFormat = is24HourFormat,
                        onToggle24Hour = { scope.launch { pinManager.set24HourFormat(it) } },
                        isDarkTheme = isDarkTheme,
                        onToggleDarkTheme = { scope.launch { pinManager.setDarkTheme(it) } },
                        isAutoBrightness = isAutoBrightness,
                        onToggleAutoBrightness = { scope.launch { pinManager.setAutoBrightness(it) } },
                        brightnessLevel = brightnessLevel,
                        onBrightnessChange = { scope.launch { pinManager.setScreenBrightnessLevel(it) } },
                        homeColumns = homeColumns,
                        onHomeColumnsChange = { scope.launch { pinManager.setHomeColumns(it) } },
                        onRequestActivationFlow = requestActivationFlow
                    )
                }
                AdminSubmenu.SECURITY -> {
                    AdminSecuritySubmenu(
                        onNavigateToAppDrawer = onNavigateToAppDrawer,
                        kioskManager = kioskManager,
                        pinManager = pinManager,
                        onRequestActivationFlow = requestActivationFlow,
                        onNavigateToNotificationFilter = { currentSubmenu = AdminSubmenu.NOTIFICATION_FILTER }
                    )
                }
                AdminSubmenu.NOTIFICATION_FILTER -> {
                    AdminNotificationsSubmenu()
                }
                AdminSubmenu.SENSORS -> {
                    if (isDeviceOwner) {
                        AdminSensorsSubmenu(
                            waveToWake = waveToWakeState,
                            liftToWake = liftToWakeState,
                            pocketProtection = pocketProtectionState,
                            onWaveChanged = {
                                scope.launch { pinManager.setWaveToWakeEnabled(it) }
                                sensorService.isWaveToWakeEnabled = it
                            },
                            onLiftChanged = {
                                liftToWakeState = it
                                sensorService.isLiftToWakeEnabled = it
                            },
                            onPocketChanged = {
                                scope.launch { pinManager.setPocketProtectionEnabled(it) }
                                sensorService.isPocketProtectionEnabled = it
                            },
                            onNavigateToSensorTest = onNavigateToSensorTest
                        )
                    } else {
                        LaunchedEffect(Unit) { currentSubmenu = AdminSubmenu.MAIN }
                    }
                }
                AdminSubmenu.UPDATES -> {
                    AdminUpdatesSubmenuEntry(
                        isDeviceOwner = isDeviceOwner,
                        isQrProvisioned = isQrProvisioned,
                        onUnavailable = { currentSubmenu = AdminSubmenu.MAIN }
                    )
                }
                AdminSubmenu.PREMIUM -> {
                    if (premiumEnabled) {
                        val entitlementManager = container.entitlementManager
                        val premiumTitles = remember(container) {
                            container.featureStateManager.catalog.features.values
                                .filter { it.isPremium }
                                .map { it.uxMetadata.title }
                        }
                        AdminPremiumSubmenu(
                            entitlementManager = entitlementManager,
                            premiumFeatureTitles = premiumTitles
                        )
                    } else {
                        // Premium is off in this build (T-300): a restored state never lands here.
                        LaunchedEffect(Unit) { currentSubmenu = AdminSubmenu.MAIN }
                    }
                }
            }
        }
    }
}
