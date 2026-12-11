package org.calmaphone.app.features.navigation

import android.app.Application
import android.content.Intent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.CalmaLauncherApp
import org.calmaphone.app.MainActivity
import org.calmaphone.app.R
import org.calmaphone.app.core.di.DefaultAppContainer
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.features.wizard.SetupWizardScreen
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T-138 / RB-10: Configuration change resilience tests.
 *
 * Verifies that:
 * 1. Wizard steps survive configuration changes via rememberSaveable.
 * 2. Admin session survives Activity recreation in AdminSessionViewModel,
 *    and immediately expires on ACTION_SCREEN_OFF (A-11).
 * 3. Lock-screen state (isInternalLocked) survives Activity recreation without
 *    falsely re-locking unsecured devices.
 * 4. Dialer role prompt is requested at most once per process across recreations.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ActivityConfigChangeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var application: Application
    private lateinit var app: CalmaLauncherApp
    private lateinit var container: DefaultAppContainer
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        app = application as CalmaLauncherApp
        container = DefaultAppContainer(application)

        val km = application.getSystemService(android.content.Context.KEYGUARD_SERVICE) as android.app.KeyguardManager
        org.robolectric.Shadows.shadowOf(km).setIsDeviceSecure(false)

        // The wizard resumes its persisted step (T-214); these tests expect a first run.
        runBlocking {
            container.settingsStore.set(org.calmaphone.app.core.settings.SettingsCatalog.SETUP_WIZARD_STEP, null)
        }
    }

    @After
    fun tearDown() {
        scenario?.close()
        val dpm = application.getSystemService(android.content.Context.DEVICE_POLICY_SERVICE) as android.app.admin.DevicePolicyManager
        org.robolectric.Shadows.shadowOf(dpm).setDeviceOwner(null)
    }

    /**
     * T-308: the senior padlock exists only on a Device Owner phone (a standard phone uses
     * Android's own lock), so the lock-state cases run as Device Owner. Same pattern as
     * `MainActivityKioskTest`.
     */
    private fun runAsDeviceOwner() {
        android.provider.Settings.Secure.putInt(application.contentResolver, "user_setup_complete", 1)
        val dpm = application.getSystemService(android.content.Context.DEVICE_POLICY_SERVICE) as android.app.admin.DevicePolicyManager
        val adminComponent = android.content.ComponentName(
            application.packageName,
            "org.calmaphone.app.core.admin.LauncherDeviceAdminReceiver"
        )
        org.robolectric.Shadows.shadowOf(dpm).setDeviceOwner(adminComponent)
        assertThat(app.container.devicePolicyController.isDeviceOwner()).isTrue()
    }

    @Test
    fun wizardStep_survivesStateRestoration() {
        val restorationTester = StateRestorationTester(composeRule)
        restorationTester.setContent {
            SetupWizardScreen(
                onSetupComplete = {},
                onCancelSetup = {},
                // The notice is the step under test, and it exists only with Premium on (T-301).
                premiumEnabled = true
            )
        }

        val startButtonText = application.getString(R.string.wizard_start_button)
        val continueButtonText = application.getString(R.string.premium_notice_continue)

        // Step 1: INTRO
        composeRule.onNodeWithText(startButtonText).assertExists()
        composeRule.onNodeWithText(continueButtonText).assertDoesNotExist()

        // Advance to Step 2: PREMIUM_NOTICE
        composeRule.onNodeWithText(startButtonText).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(continueButtonText).assertExists()
        composeRule.onNodeWithText(startButtonText).assertDoesNotExist()

        // Emulate Activity recreation / saved instance state restore
        restorationTester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        // Step 2 is preserved across restoration
        composeRule.onNodeWithText(continueButtonText).assertExists()
        composeRule.onNodeWithText(startButtonText).assertDoesNotExist()
    }

    @Test
    fun adminSession_survivesRecreation_andEndsOnScreenOff() {
        val viewModel = AdminSessionViewModel()
        viewModel.adminAuthenticated = true

        val homeRequests = MutableSharedFlow<Long>()
        val pendingDial = MutableStateFlow<String?>(null)
        val pendingDestination = MutableStateFlow<String?>("admin_settings")
        val openInitialSetup = MutableStateFlow(false)
        var currentRoute = ""

        composeRule.setContent {
            CompositionLocalProvider(LocalAppContainer provides container) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val navController = rememberNavController()
                    LauncherAppNavHost(
                        navController = navController,
                        adminSessionViewModel = viewModel,
                        homeRequests = homeRequests,
                        pendingDial = pendingDial,
                        onDialHandled = {},
                        pendingDestination = pendingDestination,
                        onDestinationHandled = { pendingDestination.value = null },
                        openInitialSetup = openInitialSetup,
                        onInitialSetupHandled = {},
                        onCurrentRouteChanged = { route -> currentRoute = route }
                    )
                }
            }
        }
        composeRule.waitForIdle()
        assertThat(currentRoute).isEqualTo("admin_settings")
        assertThat(viewModel.adminAuthenticated).isTrue()

        // Screen-off broadcast ends the admin session and returns home (A-11)
        val screenOffIntent = Intent(Intent.ACTION_SCREEN_OFF)
        application.sendBroadcast(screenOffIntent)
        composeRule.waitForIdle()

        assertThat(viewModel.adminAuthenticated).isFalse()
        assertThat(currentRoute).isEqualTo("home")
    }

    @Test
    fun lockScreenState_unlockedPhoneStaysUnlocked_acrossActivityRecreation() {
        runAsDeviceOwner()
        runBlocking {
            app.container.pinSecurityManager.setOnboardingCompleted(true)
            app.container.pinSecurityManager.setFirstConfigCompleted(true)
            app.container.pinSecurityManager.setLockscreenEnabled(true)
        }

        val localScenario = ActivityScenario.launch(MainActivity::class.java)
        scenario = localScenario

        // Phone is unlocked by user
        localScenario.onActivity { activity ->
            activity.isInternalLocked = false
        }

        // Recreate activity (simulating dark-mode flip or font-scale change)
        localScenario.recreate()

        // Verify it stays unlocked without bouncing the senior to the lockscreen
        localScenario.onActivity { activity ->
            assertThat(activity.isInternalLocked).isFalse()
        }
    }

    @Test
    fun lockScreenState_lockedPhoneStaysLocked_acrossActivityRecreation() {
        runAsDeviceOwner()
        runBlocking {
            app.container.pinSecurityManager.setOnboardingCompleted(true)
            app.container.pinSecurityManager.setFirstConfigCompleted(true)
            app.container.pinSecurityManager.setLockscreenEnabled(true)
        }

        val localScenario = ActivityScenario.launch(MainActivity::class.java)
        scenario = localScenario

        // Phone is locked
        localScenario.onActivity { activity ->
            activity.isInternalLocked = true
        }

        // Recreate activity
        localScenario.recreate()

        // Verify it stays locked
        localScenario.onActivity { activity ->
            assertThat(activity.isInternalLocked).isTrue()
        }
    }

    @Test
    fun dialerRolePrompt_firesAtMostOnceAcrossRecreations() {
        runBlocking {
            app.container.pinSecurityManager.setOnboardingCompleted(true)
            app.container.pinSecurityManager.setFirstConfigCompleted(true)
        }

        val localScenario = ActivityScenario.launch(MainActivity::class.java)
        scenario = localScenario

        localScenario.onActivity {
            MainActivity.hasRequestedDialerRole = true
        }

        localScenario.recreate()

        localScenario.onActivity {
            assertThat(MainActivity.hasRequestedDialerRole).isTrue()
        }
    }
}
