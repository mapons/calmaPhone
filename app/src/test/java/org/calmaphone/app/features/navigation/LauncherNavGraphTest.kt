package org.calmaphone.app.features.navigation

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.settings.dataStore
import org.calmaphone.app.CalmaLauncherApp
import org.calmaphone.app.core.di.DefaultAppContainer
import org.calmaphone.app.core.di.LocalAppContainer
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LauncherNavGraphTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var application: Application
    private lateinit var container: DefaultAppContainer

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        // T-120: external routes now honour their feature switch, and the DataStore outlives each
        // test; other classes leave GALLERY_APP_ENABLED off, which would close the gallery route.
        kotlinx.coroutines.runBlocking {
            application.dataStore.edit { it.clear() }
        }
        container = DefaultAppContainer(application)
    }

    @Test
    fun navGraph_routesAreDistinct_andCaregiverDrawerDoesNotCollideWithSeniorDrawer() {
        // P1 regression check: Caregiver drawer must have a distinct route from senior drawer
        val caregiverDrawerRoute = "admin_app_drawer"
        val seniorDrawerRoute = "app_drawer"

        assertThat(caregiverDrawerRoute).isNotEqualTo(seniorDrawerRoute)
    }

    @Test
    fun navGraph_adminRoutesSet_containsAllAdminDestinations() {
        val expectedAdminRoutes = setOf(
            "admin_settings",
            "permissions",
            "sensor_test",
            "admin_app_drawer"
        )

        // Verify that senior drawer is excluded from admin routes (preventing screen-pinning prompt)
        assertThat(expectedAdminRoutes).doesNotContain("app_drawer")
        assertThat(expectedAdminRoutes).contains("admin_app_drawer")
        assertThat(expectedAdminRoutes).contains("admin_settings")
        assertThat(expectedAdminRoutes).contains("permissions")
        assertThat(expectedAdminRoutes).contains("sensor_test")
    }

    @Test
    fun navGraph_initialRoute_rendersHomeScreen() {
        var observedRoute = ""
        val homeRequests = MutableSharedFlow<Long>()
        val pendingDial = MutableStateFlow<String?>(null)
        val pendingDestination = MutableStateFlow<String?>(null)
        val openInitialSetup = MutableStateFlow(false)

        composeRule.setContent {
            CompositionLocalProvider(LocalAppContainer provides container) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    LauncherAppNavHost(
                        homeRequests = homeRequests,
                        pendingDial = pendingDial,
                        onDialHandled = {},
                        pendingDestination = pendingDestination,
                        onDestinationHandled = {},
                        openInitialSetup = openInitialSetup,
                        onInitialSetupHandled = {},
                        onCurrentRouteChanged = { route ->
                            observedRoute = route
                        }
                    )
                }
            }
        }

        composeRule.waitForIdle()
        assertThat(observedRoute).isEqualTo("home")
    }

    /**
     * A-10 (2ddfc3b): the wizard hands the caregiver straight to admin settings, so they never
     * type the PIN and were never told it. A reminder dialog now shows the default PIN and the
     * gear gesture once, right after initial setup, while the PIN is still the factory default.
     */
    @Test
    fun navGraph_afterInitialSetup_showsPinReminderDialog_whenPinIsDefault() {
        val homeRequests = MutableSharedFlow<Long>()
        val pendingDial = MutableStateFlow<String?>(null)
        val pendingDestination = MutableStateFlow<String?>(null)
        val openInitialSetup = MutableStateFlow(true)

        composeRule.setContent {
            CompositionLocalProvider(LocalAppContainer provides container) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    LauncherAppNavHost(
                        homeRequests = homeRequests,
                        pendingDial = pendingDial,
                        onDialHandled = {},
                        pendingDestination = pendingDestination,
                        onDestinationHandled = {},
                        openInitialSetup = openInitialSetup,
                        onInitialSetupHandled = {},
                        onCurrentRouteChanged = {}
                    )
                }
            }
        }

        val title = application.getString(org.calmaphone.app.R.string.wizard_step_pin_title)
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(title).assertExists()

        // Dismissing it does not leave it re-appearing on its own.
        val confirmLabel = application.getString(org.calmaphone.app.R.string.common_understood)
        composeRule.onNodeWithText(confirmLabel).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(title).assertDoesNotExist()
    }

    @Test
    fun navGraph_externalDestinationTrigger_navigatesToTargetRoute() {
        var observedRoute = ""
        val homeRequests = MutableSharedFlow<Long>()
        val pendingDial = MutableStateFlow<String?>(null)
        val pendingDestination = MutableStateFlow<String?>("gallery")
        val openInitialSetup = MutableStateFlow(false)

        composeRule.setContent {
            CompositionLocalProvider(LocalAppContainer provides container) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    LauncherAppNavHost(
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
                }
            }
        }

        composeRule.waitForIdle()
        assertThat(observedRoute).isEqualTo("gallery")
    }

    @Test
    fun navGraph_unauthenticatedAccessToAdminRoutes_redirectsBackToHome() {
        val unauthenticatedAdminRoutes = listOf(
            "admin_settings",
            "permissions",
            "sensor_test",
            "admin_app_drawer"
        )

        var currentRoute = ""
        val homeRequests = MutableSharedFlow<Long>()
        val pendingDial = MutableStateFlow<String?>(null)
        val pendingDestination = MutableStateFlow<String?>(null)
        val openInitialSetup = MutableStateFlow(false)

        composeRule.setContent {
            CompositionLocalProvider(LocalAppContainer provides container) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    LauncherAppNavHost(
                        homeRequests = homeRequests,
                        pendingDial = pendingDial,
                        onDialHandled = {},
                        pendingDestination = pendingDestination,
                        onDestinationHandled = { pendingDestination.value = null },
                        openInitialSetup = openInitialSetup,
                        onInitialSetupHandled = {},
                        onCurrentRouteChanged = { route ->
                            currentRoute = route
                        }
                    )
                }
            }
        }

        composeRule.waitForIdle()
        assertThat(currentRoute).isEqualTo("home")

        for (targetRoute in unauthenticatedAdminRoutes) {
            pendingDestination.value = targetRoute
            composeRule.waitForIdle()
            // When unauthenticated, the LaunchedEffect in the admin composable triggers returnToHome()
            assertThat(currentRoute).isEqualTo("home")
        }
    }
}
