package org.calmaphone.app.features.navigation

import android.app.Application
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.di.DefaultAppContainer
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.core.settings.dataStore
import org.calmaphone.app.core.telephony.model.ActiveCallState
import org.calmaphone.app.features.call.ActiveCallScreen
import org.calmaphone.app.features.home.HomeViewModel
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Robolectric test verifying that hoisting NavController and keeping LauncherAppNavHost composed
 * prevents HomeViewModel leaks and preserves navigation state across multiple call cycles (T-170 / B-08).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RootRoutingCallSurvivalTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var application: Application
    private lateinit var container: DefaultAppContainer

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        runBlocking {
            application.dataStore.edit { it.clear() }
        }
        container = DefaultAppContainer(application)
    }

    @Test
    fun navHostAndHomeViewModel_surviveThreeCallCycles_withoutLeakOrRouteLoss() {
        val homeRequests = MutableSharedFlow<Long>()
        val pendingDial = MutableStateFlow<String?>(null)
        val pendingDestination = MutableStateFlow<String?>(null)
        val openInitialSetup = MutableStateFlow(false)
        val activeCallState = MutableStateFlow<ActiveCallState?>(null)
        var observedRoute = ""
        lateinit var hoistedNavController: NavHostController

        composeRule.setContent {
            CompositionLocalProvider(LocalAppContainer provides container) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val navController = rememberNavController()
                    hoistedNavController = navController

                    val callState by activeCallState.collectAsState()
                    val rootRoute = decideRootRoute(
                        RootRoutingState(
                            shouldRenderCall = callState != null,
                            showColdStartSplash = false,
                            onboardingCompleted = true,
                            isDeviceOwner = false,
                            isSafeMode = false,
                            isInternalLocked = false,
                            isLockscreenEnabled = false,
                            showFirstConfigWizard = false
                        )
                    )

                    Box(modifier = Modifier.fillMaxSize()) {
                        // MainNavHost stays continuously composed beneath Call overlay
                        LauncherAppNavHost(
                            navController = navController,
                            homeRequests = homeRequests,
                            pendingDial = pendingDial,
                            onDialHandled = {},
                            pendingDestination = pendingDestination,
                            onDestinationHandled = { pendingDestination.value = null },
                            openInitialSetup = openInitialSetup,
                            onInitialSetupHandled = {},
                            onCurrentRouteChanged = { route ->
                                observedRoute = route
                            }
                        )

                        if (rootRoute == RootRoute.Call && callState != null) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                ActiveCallScreen(
                                    callState = callState!!,
                                    userCanToggleHandsfree = false,
                                    onAnswerCall = {},
                                    onHangupCall = { activeCallState.value = null },
                                    onRetryCall = {}
                                )
                            }
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        assertThat(observedRoute).isEqualTo("home")

        // Capture initial HomeViewModel instance from the "home" back stack entry
        val homeEntry = hoistedNavController.getBackStackEntry("home")
        val initialHomeViewModel = ViewModelProvider(homeEntry)[HomeViewModel::class.java]
        assertThat(initialHomeViewModel).isNotNull()

        // Battery receiver registered exactly once at start
        val shadowApp = Shadows.shadowOf(application)
        val initialReceivers = shadowApp.registeredReceivers.filter {
            it.intentFilter.hasAction(Intent.ACTION_BATTERY_CHANGED)
        }
        assertThat(initialReceivers.size).isEqualTo(1)

        // Navigate away from home to "gallery"
        pendingDestination.value = "gallery"
        composeRule.waitForIdle()
        assertThat(observedRoute).isEqualTo("gallery")
        assertThat(hoistedNavController.currentDestination?.route).isEqualTo("gallery")

        // Simulate 3 consecutive call cycles
        for (cycle in 1..3) {
            // Step A: Call arrives (Ringing / Ongoing)
            activeCallState.value = ActiveCallState.Ongoing(
                contactName = "Contact $cycle",
                contactNumber = "555-000$cycle"
            )
            composeRule.waitForIdle()

            // Step B: Call ends (Hangup)
            activeCallState.value = null
            composeRule.waitForIdle()

            // Verification 1: Senior is STILL on the origin screen ("gallery"), satisfying S-19
            assertThat(observedRoute).isEqualTo("gallery")
            assertThat(hoistedNavController.currentDestination?.route).isEqualTo("gallery")

            // Verification 2: HomeViewModel instance identity is preserved (zero instance churn/leak)
            val currentHomeEntry = hoistedNavController.getBackStackEntry("home")
            val currentHomeViewModel = ViewModelProvider(currentHomeEntry)[HomeViewModel::class.java]
            assertThat(currentHomeViewModel).isSameInstanceAs(initialHomeViewModel)

            // Verification 3: Battery receiver registered exactly once across all 3 cycles (no leaks)
            val registeredReceivers = shadowApp.registeredReceivers.filter {
                it.intentFilter.hasAction(Intent.ACTION_BATTERY_CHANGED)
            }
            assertThat(registeredReceivers.size).isEqualTo(1)
        }
    }
}
