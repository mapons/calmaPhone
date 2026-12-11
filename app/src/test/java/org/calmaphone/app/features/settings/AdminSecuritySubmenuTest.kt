package org.calmaphone.app.features.settings

import android.app.Application
import android.provider.Settings
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.core.admin.PinSecurityManager
import org.calmaphone.app.core.di.TestDispatcherProvider
import org.calmaphone.app.core.settings.dataStore
import org.calmaphone.app.core.theme.CalmaLauncherTheme
import org.calmaphone.app.features.settings.viewmodel.AdminSecurityViewModel
import org.calmaphone.app.testing.FakeDevicePolicyController
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * T-313: Seguridad offers the lock-type choice (Device Owner) or the managed-by-Android card
 * (standard), no longer carries the external-apps switch, stacks its two system buttons full
 * width, and opens the notification filter through a callback.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdminSecuritySubmenuTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var application: Application
    private lateinit var pinManager: PinSecurityManager
    private var filterOpened = 0

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        runBlocking { application.dataStore.edit { it.clear() } }
        pinManager = PinSecurityManager(application)
    }

    private fun string(id: Int) = application.getString(id)

    private fun show(isDeviceOwner: Boolean) {
        val kiosk = FakeDevicePolicyController(deviceOwner = isDeviceOwner)
        val viewModel = AdminSecurityViewModel(
            application = application,
            kioskManagerOverride = kiosk,
            pinManagerOverride = pinManager,
            dispatchersOverride = TestDispatcherProvider()
        )
        composeRule.setContent {
            CalmaLauncherTheme {
                AdminSecuritySubmenu(
                    onNavigateToAppDrawer = {},
                    kioskManager = kiosk,
                    pinManager = pinManager,
                    viewModel = viewModel,
                    onRequestActivationFlow = {},
                    onNavigateToNotificationFilter = { filterOpened++ }
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun deviceOwner_choosingAndroidLock_writesTheSetting_andChoosingThePadlockWritesItBack() {
        show(isDeviceOwner = true)
        assertThat(runBlocking { pinManager.isLockscreenEnabled.first() }).isTrue()

        composeRule.onNodeWithText(string(R.string.security_lock_option_android)).performClick()
        composeRule.waitUntil(5000) { !runBlocking { pinManager.isLockscreenEnabled.first() } }

        composeRule.onNodeWithText(string(R.string.security_lock_option_padlock)).performClick()
        composeRule.waitUntil(5000) { runBlocking { pinManager.isLockscreenEnabled.first() } }
    }

    @Test
    fun standardMode_showsTheManagedByAndroidCard_andNoLockTypeChoice() {
        show(isDeviceOwner = false)

        composeRule.onNodeWithText(string(R.string.security_lock_managed_by_android)).assertIsDisplayed()
        composeRule.onAllNodesWithText(string(R.string.security_lock_type_title)).assertCountEquals(0)
    }

    @Test
    fun theExternalAppsSwitchIsNoLongerInSecurity() {
        show(isDeviceOwner = false)

        composeRule.onAllNodesWithText(string(R.string.security_external_apps_title)).assertCountEquals(0)
        composeRule.onAllNodesWithText(string(R.string.security_external_apps_allowed)).assertCountEquals(0)
        composeRule.onAllNodesWithText(string(R.string.security_external_apps_disallowed)).assertCountEquals(0)
    }

    @Test
    fun theTwoSystemButtons_areStackedAtTheSameFullWidth() {
        show(isDeviceOwner = false)

        val allApps = composeRule.onNodeWithText(string(R.string.security_all_apps_button)).performScrollTo()
        val settings = composeRule.onNodeWithText(string(R.string.security_android_settings_button)).performScrollTo()
        val a = allApps.fetchSemanticsNode().boundsInRoot
        val s = settings.fetchSemanticsNode().boundsInRoot

        assertThat(a.width).isEqualTo(s.width)
        assertThat(s.top).isAtLeast(a.bottom)
        assertThat(a.left).isEqualTo(s.left)
    }

    @Test
    fun androidSettingsButton_opensAndroidSettings() {
        show(isDeviceOwner = false)

        composeRule.onNodeWithText(string(R.string.security_android_settings_button)).performScrollTo().performClick()
        composeRule.waitForIdle()

        val started = shadowOf(application).nextStartedActivity
        assertThat(started).isNotNull()
        assertThat(started.action).isEqualTo(Settings.ACTION_SETTINGS)
    }

    @Test
    fun theNotificationFilterRow_invokesTheNavigationCallback() {
        show(isDeviceOwner = false)

        composeRule.onNodeWithText(string(R.string.admin_notification_filter_title)).performScrollTo().performClick()

        assertThat(filterOpened).isEqualTo(1)
    }
}
