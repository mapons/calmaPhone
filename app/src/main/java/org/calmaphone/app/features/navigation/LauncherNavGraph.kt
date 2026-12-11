package org.calmaphone.app.features.navigation

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.filled.Phone
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import org.calmaphone.app.core.designsystem.SeniorBackBar
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.core.policy.ExternalDestinations
import org.calmaphone.app.core.policy.HomeTiles
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.features.appdrawer.AppDrawerScreen
import org.calmaphone.app.features.camera.CameraScreen
import org.calmaphone.app.features.calmawa.ui.CalmaWaContactDetailScreen
import org.calmaphone.app.features.calmawa.ui.CalmaWaContactListScreen
import org.calmaphone.app.features.calmawa.ui.CalmaWaViewModel
import org.calmaphone.app.features.contacts.ContactsAppScreen
import org.calmaphone.app.features.dialer.DialerScreen
import org.calmaphone.app.features.dialer.ExternalDialBlockedDialog
import org.calmaphone.app.features.gallery.GalleryScreen
import org.calmaphone.app.features.home.HomeScreen
import org.calmaphone.app.features.identity.UserIdentityScreen
import org.calmaphone.app.features.map.CalmaMapScreen
import org.calmaphone.app.features.pin.AdminPinScreen
import org.calmaphone.app.features.settings.AdminSettingsScreen
import org.calmaphone.app.features.settings.PermissionsScreen
import org.calmaphone.app.features.settings.SensorTestScreen
import org.calmaphone.app.features.intro.CalmaIntroScreen
import org.calmaphone.app.features.sms.SmsScreenEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import org.calmaphone.app.MainActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableLongStateOf

/**
 * The launcher's navigation graph (M-03).
 *
 * Lifted out of `MainActivity`, which was 1,339 lines holding four broadcast receivers, the kiosk
 * state machine, the window flags, this graph and the bottom bar. Nothing about a navigation graph
 * needs to be in an Activity, and while it was there nobody could read either one without reading
 * both.
 */
@Composable
fun LauncherAppNavHost(
    navController: NavHostController = rememberNavController(),
    adminSessionViewModel: AdminSessionViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
    homeRequests: Flow<Long>,
    pendingDial: StateFlow<String?>,
    onDialHandled: () -> Unit,
    pendingDestination: StateFlow<String?> = MutableStateFlow(null),
    onDestinationHandled: () -> Unit = {},
    openInitialSetup: StateFlow<Boolean>,
    onInitialSetupHandled: () -> Unit,
    onCurrentRouteChanged: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val container = org.calmaphone.app.core.di.LocalAppContainer.current

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: "home"

    LaunchedEffect(currentRoute) {
        onCurrentRouteChanged(currentRoute)
    }

    LaunchedEffect(Unit) {
        homeRequests.collect {
            if (navController.currentDestination?.route != "home") {
                navController.popBackStack("home", false)
            }
        }
    }

    // C-08: reaching the admin console requires having passed the PIN gate in this process.
    // Navigation alone must never grant admin, because MainActivity is exported and any app can
    // ask it to navigate. Held in memory only: it dies with the process, never persisted.
    // T-138: held in AdminSessionViewModel to survive Activity configuration changes (font scale, dark mode).

    // A-11: the admin session ends when the screen goes off. The flag lived for the whole process,
    // so a caregiver who put the phone down on admin settings handed it back to the senior with
    // uninstall, PIN change and every feature switch one wake-up away. The next entry asks for the
    // PIN again.
    val latestRoute = androidx.compose.runtime.rememberUpdatedState(currentRoute)
    androidx.compose.runtime.DisposableEffect(context) {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context?, intent: Intent?) {
                if (intent?.action != Intent.ACTION_SCREEN_OFF) return
                adminSessionViewModel.onScreenOff()
                if (latestRoute.value in ADMIN_ROUTES) navController.returnToHome()
            }
        }
        androidx.core.content.ContextCompat.registerReceiver(
            context,
            receiver,
            android.content.IntentFilter(Intent.ACTION_SCREEN_OFF),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (e: IllegalArgumentException) {
                // Already gone.
                android.util.Log.d("LauncherNavGraph", "Screen off receiver already unregistered", e)
            }
        }
    }

    // A-10: the wizard hands the caregiver straight to admin settings, so they never type the PIN
    // and were never told it, nor how to come back. Said once, right after setup.
    val initialSetup by openInitialSetup.collectAsState()
    LaunchedEffect(initialSetup) {
        if (initialSetup) {
            // Produced only by SetupWizardScreen.onSetupComplete, in-process: the caregiver just
            // finished the wizard on the device, so this is an authenticated entry.
            adminSessionViewModel.adminAuthenticated = true
            navController.navigate("admin_settings") { popUpTo("home") }
            onInitialSetupHandled()
            val pins = container.pinSecurityManager
            adminSessionViewModel.showPinReminder = pins.isPinDefaultValue()
        }
    }

    if (adminSessionViewModel.showPinReminder) {
        org.calmaphone.app.core.designsystem.SeniorDialog(
            title = androidx.compose.ui.res.stringResource(org.calmaphone.app.R.string.wizard_step_pin_title),
            message = androidx.compose.ui.res.stringResource(
                org.calmaphone.app.R.string.wizard_step_pin_desc,
                org.calmaphone.app.core.admin.PinSecurityManager.DEFAULT_PIN
            ) + "\n\n" + androidx.compose.ui.res.stringResource(org.calmaphone.app.R.string.admin_access_hint),
            confirmLabel = androidx.compose.ui.res.stringResource(org.calmaphone.app.R.string.common_understood),
            onConfirm = { adminSessionViewModel.showPinReminder = false },
            onDismiss = { adminSessionViewModel.showPinReminder = false }
        )
    }

    var openPhoneInHistory by remember { mutableStateOf(false) }

    // M-06: Premium. Reaching this graph is what "the app is in use" means, so the trial clock
    // starts here, once; every return to the foreground re-checks the clock and the store.
    val entitlementManager = container.entitlementManager
    LaunchedEffect(entitlementManager) {
        entitlementManager.startTrialIfNeeded()
    }
    val entitlementScope = androidx.compose.runtime.rememberCoroutineScope()
    androidx.lifecycle.compose.LifecycleResumeEffect(entitlementManager) {
        entitlementScope.launch { entitlementManager.refresh() }
        onPauseOrDispose { }
    }

    // Calma WA without Premium is a shortcut to WhatsApp itself: the tile keeps working, it just
    // no longer opens the simplified contact list.
    val featureStateManager = container.featureStateManager
    val featureStates by featureStateManager.featureStatesFlow.collectAsState()
    val calmaWaState = featureStates[HomeTiles.FeatureIds.CALMA_WA]
    val calmaWaFallbackToShortcut = calmaWaState?.isPremiumLocked == true || calmaWaState?.isDegraded == true
    val openCalmaWa: () -> Unit = {
        if (calmaWaFallbackToShortcut) {
            CalmaWaViewModel.openWhatsAppChatsTab(context)
        } else {
            navController.navigate("calma_wa")
        }
    }

    // T-120: the caregiver switches that external requests must honour are read from the settings
    // snapshot, synchronously -- the read every other main-thread decision in the app makes
    // (MainActivity.onResume, Home's first frame). Navigation must run on the main thread, and a
    // suspending read in front of navigate() would leave that to whichever dispatcher resumes the
    // effect. The snapshot follows a write within moments, and a caregiver's switch is flipped
    // long before any request it is meant to stop.
    val settingsStore = container.settingsStore

    // Phone number from an external app (tel: URI): opens the dialer, which never dials it
    // without the senior confirming (T-120).
    //
    // T-120: only while the caregiver has the phone app on. With it off the senior has no way to
    // this screen from Home, so another app must not open it for them either. The number reaches
    // DialerScreen through dialForPhoneScreen, set only once that check passed, so the screen can
    // never pick up a request the check turned down.
    val pendingNumber by pendingDial.collectAsState()
    var dialForPhoneScreen by remember { mutableStateOf<String?>(null) }
    var showExternalDialBlocked by remember { mutableStateOf(false) }
    LaunchedEffect(pendingNumber) {
        val number = pendingNumber ?: return@LaunchedEffect
        val phoneAppEnabled = settingsStore.now(SettingsCatalog.PHONE_APP_ENABLED)
        if (phoneAppEnabled) {
            dialForPhoneScreen = number
            navController.navigate("phone") {
                popUpTo("home")
                launchSingleTop = true
            }
        } else {
            navController.returnToHome()
            // Just opening the phone app has nothing to explain; a number that goes nowhere does.
            if (number.isNotBlank()) showExternalDialBlocked = true
        }
        onDialHandled()
    }

    if (showExternalDialBlocked) {
        ExternalDialBlockedDialog(onDismiss = { showExternalDialBlocked = false })
    }

    val destToOpen by pendingDestination.collectAsState()
    LaunchedEffect(destToOpen) {
        val dest = destToOpen ?: return@LaunchedEffect
        // T-120 (SEC-11): a route whose feature the caregiver switched off is not opened from
        // outside either; the request lands on Home instead.
        val switchedOn = ExternalDestinations.isSwitchedOn(dest) { toggle ->
            settingsStore.now(toggle)
        }
        if (switchedOn) {
            navController.navigate(dest) {
                popUpTo("home")
                launchSingleTop = true
            }
        } else {
            navController.returnToHome()
        }
        onDestinationHandled()
    }

    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val safeTopPadding = maxOf(cutoutTop, statusBarTop, 28.dp)
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // Navigation bar insets do not account for rounded screen corners under gesture navigation;
    // ensure minimum bottom padding so buttons are not clipped on sub-screens.
    val safeBottomPadding = maxOf(navBarBottom, 18.dp)
    val contentTopPadding = if (currentRoute == "home") 0.dp else safeTopPadding
    // On home screen: tiles adapt closer to the bottom (8.dp) when nav bar is hidden;
    // if nav bar is deployed, reactively shifts up by navBarBottom + 4.dp to prevent any overlap.
    val contentBottomPadding = if (currentRoute == "home") {
        if (navBarBottom > 0.dp) navBarBottom + 4.dp else 8.dp
    } else {
        safeBottomPadding
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
            .padding(top = contentTopPadding, bottom = contentBottomPadding)
    ) {
        // Main Screen Content Area (weight 1f)
        Box(modifier = Modifier.weight(1f)) {
            NavHost(
                navController = navController,
                startDestination = "home",
                modifier = Modifier.fillMaxSize(),
                // Instant transition without animations: snappy and lightweight for low-end hardware
                enterTransition = { androidx.compose.animation.EnterTransition.None },
                exitTransition = { androidx.compose.animation.ExitTransition.None },
                popEnterTransition = { androidx.compose.animation.EnterTransition.None },
                popExitTransition = { androidx.compose.animation.ExitTransition.None }
            ) {
                composable("home") {
                    HomeScreen(
                        onNavigateToMessages = { navController.navigate("sms") },
                        onNavigateToAdminPin = { navController.navigate("admin_pin") },
                        onNavigateToPhone = { navController.navigate("phone") },
                        onNavigateToCamera = {
                            context.startActivity(Intent(context, org.calmaphone.app.features.camera.CameraActivity::class.java))
                        },
                        onNavigateToGallery = { navController.navigate("gallery") },
                        onNavigateToContacts = { navController.navigate("contacts") },
                        onNavigateToIdentity = { navController.navigate("identity") },
                        onNavigateToMap = { navController.navigate("map") },
                        onNavigateToAppDrawer = { navController.navigate("app_drawer") },
                        onNavigateToPhoneHistory = {
                            openPhoneInHistory = true
                            navController.navigate("phone") { popUpTo("home") }
                        },
                        onNavigateToCalmaWa = openCalmaWa,
                        // T-213 R-03: a WhatsApp alert with one sender opens that chat, not the list.
                        onOpenCalmaWaChat = { sender ->
                            if (calmaWaFallbackToShortcut) {
                                CalmaWaViewModel.openWhatsAppChatsTab(context)
                            } else {
                                navController.navigate("calma_wa?sender=${android.net.Uri.encode(sender)}")
                            }
                        }
                    )
                }

                composable("gallery") {
                    GalleryScreen(onNavigateBack = { navController.popBackStack() })
                }

                composable("contacts") {
                    ContactsAppScreen(
                        onNavigateBack = { navController.popBackStack() }
                    )
                }

                composable("identity") {
                    UserIdentityScreen(onNavigateBack = { navController.popBackStack() })
                }

                composable("map") {
                    CalmaMapScreen(onNavigateBack = { navController.popBackStack() })
                }

                composable("phone") {
                    DialerScreen(
                        initialNumber = dialForPhoneScreen,
                        onInitialNumberHandled = { dialForPhoneScreen = null },
                        openInHistory = openPhoneInHistory,
                        onHistoryHandled = { openPhoneInHistory = false },
                        onNavigateBack = { navController.popBackStack() }
                    )
                }

                composable("sms") {
                    SmsScreenEntry(
                        onNavigateBack = { navController.returnToHome() }
                    )
                }

                composable("camera") {
                    CameraScreen(onNavigateBack = { navController.popBackStack() })
                }

                composable(
                    route = "calma_wa?sender={sender}",
                    arguments = listOf(
                        androidx.navigation.navArgument("sender") {
                            type = androidx.navigation.NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    )
                ) { backStackEntry ->
                    val calmaWaViewModel: CalmaWaViewModel =
                        androidx.lifecycle.viewmodel.compose.viewModel(factory = CalmaWaViewModel.Factory)
                    CalmaWaContactListScreen(
                        viewModel = calmaWaViewModel,
                        onContactSelected = { contactId ->
                            navController.navigate("calma_wa_detail/$contactId")
                        },
                        onNavigateBack = { navController.popBackStack() },
                        autoOpenSenderName = backStackEntry.arguments?.getString("sender")
                    )
                }

                composable(
                    route = "calma_wa_detail/{contactId}",
                    arguments = listOf(
                        androidx.navigation.navArgument("contactId") {
                            type = androidx.navigation.NavType.StringType
                        }
                    )
                ) { backStackEntry ->
                    val contactId = backStackEntry.arguments?.getString("contactId") ?: ""
                    val calmaWaViewModel: CalmaWaViewModel =
                        androidx.lifecycle.viewmodel.compose.viewModel(factory = CalmaWaViewModel.Factory)
                    CalmaWaContactDetailScreen(
                        contactId = contactId,
                        viewModel = calmaWaViewModel,
                        onNavigateBack = { navController.popBackStack() }
                    )
                }

                composable("intro") {
                    CalmaIntroScreen(
                        onProceed = { navController.returnToHome() },
                        showProceedButton = true
                    )
                }


                composable("admin_pin") {
                    AdminPinScreen(
                        onPinSuccess = {
                            adminSessionViewModel.adminAuthenticated = true
                            navController.navigate("admin_settings") {
                                popUpTo("home")
                            }
                        },
                        onNavigateBack = { navController.returnToHome() }
                    )
                }

                composable("admin_settings") {
                    if (!adminSessionViewModel.adminAuthenticated) {
                        // Reached without passing the PIN gate (an external intent, or a stale back
                        // stack restored after process death). Send the user home instead.
                        LaunchedEffect(Unit) {
                            navController.returnToHome()
                        }
                        return@composable
                    }
                    AdminSettingsScreen(
                        onNavigateToAppDrawer = { navController.navigate("admin_app_drawer") },
                        onNavigateToSensorTest = { navController.navigate("sensor_test") },
                        onNavigateToPermissions = { navController.navigate("permissions") },
                        onNavigateBack = { navController.returnToHome() }
                    )
                }

                composable("permissions") {
                    if (!adminSessionViewModel.adminAuthenticated) {
                        LaunchedEffect(Unit) {
                            navController.returnToHome()
                        }
                        return@composable
                    }
                    PermissionsScreen(
                        onNavigateBack = {
                            navController.navigate("admin_settings") {
                                popUpTo("admin_settings") { inclusive = true }
                            }
                        }
                    )
                }

                composable("sensor_test") {
                    if (!adminSessionViewModel.adminAuthenticated) {
                        LaunchedEffect(Unit) {
                            navController.returnToHome()
                        }
                        return@composable
                    }
                    SensorTestScreen(
                        onNavigateBack = {
                            navController.navigate("admin_settings") {
                                popUpTo("admin_settings") { inclusive = true }
                            }
                        }
                    )
                }

                // Caregiver toolbox: displays all installed applications.
                composable("admin_app_drawer") {
                    if (!adminSessionViewModel.adminAuthenticated) {
                        LaunchedEffect(Unit) {
                            navController.returnToHome()
                        }
                        return@composable
                    }
                    AppDrawerScreen(
                        onNavigateBack = {
                            navController.navigate("admin_settings") {
                                popUpTo("admin_settings") { inclusive = true }
                            }
                        }
                    )
                }

                // Senior user drawer: displays allowed apps overflowing from the Home screen.
                composable("app_drawer") {
                    AppDrawerScreen(
                        onlyAllowedApps = true,
                        // C-07: built-in tiles that no longer fit on the Home grid are reachable
                        // here, so the drawer needs their navigation actions.
                        builtinActions = mapOf(
                            HomeTiles.CALMA_WA to openCalmaWa,
                            HomeTiles.SMS to { navController.navigate("sms"); Unit },
                            HomeTiles.CAMERA to {
                                context.startActivity(
                                    Intent(context, org.calmaphone.app.features.camera.CameraActivity::class.java)
                                )
                            },
                            HomeTiles.GALLERY to { navController.navigate("gallery"); Unit },
                            HomeTiles.CONTACTS to { navController.navigate("contacts"); Unit },
                            HomeTiles.IDENTITY to { navController.navigate("identity"); Unit },
                            HomeTiles.MAP to { navController.navigate("map"); Unit }
                        ),
                        onNavigateBack = {
                            navController.returnToHome()
                        }
                    )
                }
            }
        }

        // D-07: the shared back bar. This was a line-for-line copy of the one in
        // CameraActivity, and nothing kept the two in step.
        //
        // On Home the bar is not drawn and its height is not reserved: Home fills the screen, and
        // reserving 84dp there would leave a band of background under the grid.
        if (currentRoute != "home") {
            val backDispatcher = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current
                ?.onBackPressedDispatcher
            SeniorBackBar(
                onBack = {
                    if (backDispatcher != null) {
                        backDispatcher.onBackPressed()
                    } else {
                        navController.returnToHome()
                    }
                }
            )
        }
    }
}

/**
 * Returns to the launcher desktop by popping back to the Home entry that is already there.
 *
 * Every "back to the desktop" action used to be `navigate("home") { popUpTo("home") { inclusive =
 * true } }`, which destroys the Home back stack entry and pushes a brand new one. Destroying the
 * entry clears its `ViewModelStore`, so `HomeViewModel` was rebuilt from scratch on every return
 * -- and a fresh one starts at `HomeUiState()`'s defaults, where Phone, WhatsApp, Messages, Camera
 * and Gallery are all on, there are no favourite apps, no drawer tile and two columns. The real
 * configuration only arrives once the DataStore flows re-emit, so the senior saw the grid rearrange
 * itself for a few frames -- tiles appearing and disappearing -- every time they came back from
 * Messages. The clock, the battery reading and the notification feed were reset with it.
 *
 * Home is the start destination, so it is always at the bottom of the stack; popping to it clears
 * everything above and leaves the desktop exactly as it was. The fallback covers the case where it
 * somehow is not there, so the back action can never become a no-op.
 *
 * Already on Home it does nothing. popBackStack reports false there because there is nothing to
 * pop, and the fallback would then rebuild the very entry this function exists to preserve; the
 * external-request gates (T-120) can call it while the senior is sitting on Home.
 */
private fun NavController.returnToHome() {
    if (currentDestination?.route == "home") return
    if (!popBackStack("home", /* inclusive = */ false)) {
        navigate("home") { popUpTo("home") { inclusive = true } }
    }
}

/** A-11: routes that belong to the caregiver and close when the screen goes off. */
private val ADMIN_ROUTES = setOf("admin_pin", "admin_settings", "permissions", "sensor_test", "admin_app_drawer")
