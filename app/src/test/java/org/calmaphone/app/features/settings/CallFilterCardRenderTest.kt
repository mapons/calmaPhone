package org.calmaphone.app.features.settings

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.core.admin.PinSecurityManager
import org.calmaphone.app.core.telephony.CallFilterMode
import org.calmaphone.app.core.telephony.CalmaCallScreeningService
import org.calmaphone.app.core.telephony.CalmaInCallService
import org.calmaphone.app.features.settings.phone.AdminPhoneSubmenu
import org.calmaphone.app.features.settings.viewmodel.AdminPhoneViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CallFilterCardRenderTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var application: Application
    private lateinit var pinManager: PinSecurityManager
    private val context: Context
        get() = application

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        pinManager = PinSecurityManager(application)
        CalmaInCallService.resetOverridesForTesting()
        CalmaCallScreeningService.resetOverridesForTesting()
    }

    @After
    fun tearDown() {
        CalmaInCallService.resetOverridesForTesting()
        CalmaCallScreeningService.resetOverridesForTesting()
    }

    @Test
    fun stateMatrix_dialerRole_rendersActiveDialerStatus() {
        CalmaInCallService.isDefaultDialerOverride = true
        CalmaCallScreeningService.isCallScreeningRoleHeldOverride = false

        runBlocking {
            pinManager.setCallFilterMode(CallFilterMode.CONTACTS_ONLY)
        }

        val viewModel = AdminPhoneViewModel(application, pinManagerOverride = pinManager)

        composeRule.setContent {
            AdminPhoneSubmenu(viewModel = viewModel)
        }

        val activeDialerTitle = context.getString(R.string.call_filter_status_active_dialer_title)
        val activeDialerDesc = context.getString(R.string.call_filter_status_active_dialer_desc)

        composeRule.onNodeWithText(activeDialerTitle).assertExists()
        composeRule.onNodeWithText(activeDialerDesc).assertExists()
    }

    @Test
    fun stateMatrix_screeningRole_rendersActiveScreeningStatusAndDisplacedApps() {
        CalmaInCallService.isDefaultDialerOverride = false
        CalmaCallScreeningService.isCallScreeningRoleHeldOverride = true
        CalmaCallScreeningService.displacedAppsOverride = listOf("Carrier Spam Guard")

        runBlocking {
            pinManager.setCallFilterMode(CallFilterMode.FAVORITES_ONLY)
        }

        val viewModel = AdminPhoneViewModel(application, pinManagerOverride = pinManager)

        composeRule.setContent {
            AdminPhoneSubmenu(viewModel = viewModel)
        }

        val activeScreeningTitle = context.getString(R.string.call_filter_status_active_screening_title)
        val activeScreeningDesc = context.getString(R.string.call_filter_status_active_screening_desc)
        val displacedNote = context.getString(R.string.call_filter_displaced_apps_note, "Carrier Spam Guard")

        composeRule.onNodeWithText(activeScreeningTitle).assertExists()
        composeRule.onNodeWithText(activeScreeningDesc).assertExists()
        composeRule.onNodeWithText(displacedNote).assertExists()
    }

    @Test
    fun stateMatrix_neitherRole_rendersInactiveWarningAndFixRoute() {
        CalmaInCallService.isDefaultDialerOverride = false
        CalmaCallScreeningService.isCallScreeningRoleHeldOverride = false
        CalmaCallScreeningService.isCallScreeningRoleAvailableOverride = true

        runBlocking {
            pinManager.setCallFilterMode(CallFilterMode.CONTACTS_ONLY)
        }

        val viewModel = AdminPhoneViewModel(application, pinManagerOverride = pinManager)

        composeRule.setContent {
            AdminPhoneSubmenu(viewModel = viewModel)
        }

        val inactiveTitle = context.getString(R.string.call_filter_status_inactive_title)
        val inactiveReason = context.getString(R.string.call_filter_inactive_needs_screening_role)
        val actionText = context.getString(R.string.call_filter_action_enable_screening)

        composeRule.onNodeWithText(inactiveTitle).assertExists()
        composeRule.onNodeWithText(inactiveReason).assertExists()
        composeRule.onNodeWithText(actionText).assertExists()
    }

    @Test
    fun stateMatrix_filterDisabled_doesNotRenderStatusBanner() {
        CalmaInCallService.isDefaultDialerOverride = false
        CalmaCallScreeningService.isCallScreeningRoleHeldOverride = false

        runBlocking {
            pinManager.setCallFilterMode(CallFilterMode.ALL)
        }

        val viewModel = AdminPhoneViewModel(application, pinManagerOverride = pinManager)

        composeRule.setContent {
            AdminPhoneSubmenu(viewModel = viewModel)
        }

        val inactiveTitle = context.getString(R.string.call_filter_status_inactive_title)
        val activeDialerTitle = context.getString(R.string.call_filter_status_active_dialer_title)
        val activeScreeningTitle = context.getString(R.string.call_filter_status_active_screening_title)

        composeRule.onNodeWithText(inactiveTitle).assertDoesNotExist()
        composeRule.onNodeWithText(activeDialerTitle).assertDoesNotExist()
        composeRule.onNodeWithText(activeScreeningTitle).assertDoesNotExist()
    }
}
