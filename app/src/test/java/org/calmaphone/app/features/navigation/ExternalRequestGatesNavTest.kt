package org.calmaphone.app.features.navigation

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.CalmaLauncherApp
import org.calmaphone.app.R
import org.calmaphone.app.core.di.DefaultAppContainer
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.core.settings.BooleanSetting
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.dataStore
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
 * T-120: requests from other apps honour the caregiver's feature switches.
 *
 * SEC-11: the camera, gallery and SMS routes opened from OPEN_DESTINATION even when switched off.
 * SEC-01: a tel: link opened the phone app even when the caregiver had switched it off.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExternalRequestGatesNavTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var application: Application
    private lateinit var container: DefaultAppContainer

    private var currentRoute = ""
    private var dialHandled = false
    private val pendingDial = MutableStateFlow<String?>(null)
    private val pendingDestination = MutableStateFlow<String?>(null)
    private val written = mutableMapOf<BooleanSetting, Boolean>()

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        runBlocking { application.dataStore.edit { it.clear() } }
    }

    /** The DataStore outlives the test; leave no switch behind for the next class. */
    @After
    fun tearDown() {
        runBlocking { application.dataStore.edit { it.clear() } }
    }

    /**
     * Writes a switch straight to the DataStore, before [showLauncher] creates the container.
     *
     * The graph reads the settings snapshot. A store created after the write takes its first
     * snapshot from the file as it now is, so there is no later update to wait for.
     */
    private fun set(setting: BooleanSetting, value: Boolean) {
        runBlocking { application.dataStore.edit { setting.write(it, value) } }
        written[setting] = value
    }

    private fun awaitUntil(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Timed out waiting for $what" }
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(10))
        }
    }

    private fun showLauncher() {
        container = DefaultAppContainer(application)
        awaitUntil("the container's settings snapshot") {
            written.all { (setting, value) -> container.settingsStore.now(setting) == value }
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalAppContainer provides container) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    LauncherAppNavHost(
                        homeRequests = MutableSharedFlow(),
                        pendingDial = pendingDial,
                        onDialHandled = {
                            pendingDial.value = null
                            dialHandled = true
                        },
                        pendingDestination = pendingDestination,
                        onDestinationHandled = { pendingDestination.value = null },
                        openInitialSetup = MutableStateFlow(false),
                        onInitialSetupHandled = {},
                        onCurrentRouteChanged = { route -> currentRoute = route }
                    )
                }
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) { currentRoute == "home" }
    }

    private fun isShown(text: String): Boolean =
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `the camera route with the camera switched off lands on Home`() {
        set(SettingsCatalog.CAMERA_APP_ENABLED, false)
        showLauncher()

        // Away from Home first, so landing there is an observable move and not just staying put.
        pendingDestination.value = "gallery"
        composeRule.waitUntil(timeoutMillis = 5_000) { currentRoute == "gallery" }

        pendingDestination.value = "camera"
        composeRule.waitUntil(timeoutMillis = 5_000) { pendingDestination.value == null }
        composeRule.waitForIdle()

        assertThat(currentRoute).isEqualTo("home")
    }

    @Test
    fun `the gallery route with the gallery switched off stays on Home`() {
        set(SettingsCatalog.GALLERY_APP_ENABLED, false)
        showLauncher()

        pendingDestination.value = "gallery"
        composeRule.waitUntil(timeoutMillis = 5_000) { pendingDestination.value == null }
        composeRule.waitForIdle()

        assertThat(currentRoute).isEqualTo("home")
    }

    @Test
    fun `a tel link with the phone app switched off stays on Home and says why`() {
        set(SettingsCatalog.PHONE_APP_ENABLED, false)
        showLauncher()

        pendingDial.value = "600111222"
        composeRule.waitUntil(timeoutMillis = 5_000) { dialHandled }
        composeRule.waitForIdle()

        assertThat(currentRoute).isEqualTo("home")
        assertThat(isShown(application.getString(R.string.external_dial_blocked_title))).isTrue()
        assertThat(isShown(application.getString(R.string.external_dial_confirm_title))).isFalse()
    }

    @Test
    fun `a tel link with the phone app on opens the phone app, which asks before dialling`() {
        // The phone screen takes its keypad state from the application's own settings snapshot,
        // which follows the clear in setUp asynchronously; another class may have left it on.
        val pins = (application as CalmaLauncherApp).container.pinSecurityManager
        awaitUntil("the keypad to read as off") { !pins.isKeypadDialEnabledNow() }
        showLauncher()

        pendingDial.value = "600111222"
        composeRule.waitUntil(timeoutMillis = 5_000) { currentRoute == "phone" }
        val confirmTitle = application.getString(R.string.external_dial_confirm_title)
        composeRule.waitUntil(timeoutMillis = 5_000) { isShown(confirmTitle) }

        assertThat(dialHandled).isTrue()
        assertThat(isShown("600111222")).isTrue()
    }
}
