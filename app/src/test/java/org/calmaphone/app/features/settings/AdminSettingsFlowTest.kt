package org.calmaphone.app.features.settings

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.admin.PinSecurityManager
import org.calmaphone.app.core.policy.DeviceCapabilities
import org.calmaphone.app.core.policy.ObservedState
import org.calmaphone.app.core.policy.SetupRequirements
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import org.calmaphone.app.R
import org.calmaphone.app.features.settings.main.AdminHealthBanner
import org.calmaphone.app.features.settings.main.AdminMainMenu
import org.calmaphone.app.features.settings.main.AdminSectionHeader
import org.calmaphone.app.features.settings.main.AdminSettingsHeader
import org.junit.Rule

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdminSettingsFlowTest {

    // An Android compose rule (not createComposeRule) so the Back tests can reach the activity's
    // OnBackPressedDispatcher, the only Back path with targetSdk 36.
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var application: Application
    private lateinit var pinManager: PinSecurityManager

    @Before
    fun setUp() = runTest {
        application = ApplicationProvider.getApplicationContext()
        pinManager = PinSecurityManager(application)
    }

    @Test
    fun setupRequirements_whenAllPermissionsGranted_evaluatesToAllRequiredGranted() {
        val state = ObservedState(
            corePermissionsGranted = true,
            isDefaultDialer = true,
            isDefaultHome = true,
            isDndGranted = true,
            isOverlayGranted = true,
            isDeviceAdmin = true
        )
        val capabilities = DeviceCapabilities.of(isDeviceOwner = false)
        val setupStatus = SetupRequirements.evaluate(state, capabilities)
        assertThat(setupStatus.allRequiredGranted).isTrue()
        assertThat(setupStatus.missing).isEmpty()
    }

    @Test
    fun setupRequirements_whenCoreMissing_identifiesMissingCorrectly() {
        val state = ObservedState(
            corePermissionsGranted = false,
            isDefaultDialer = false,
            isDefaultHome = false,
            isDndGranted = false,
            isOverlayGranted = false,
            isDeviceAdmin = false
        )
        val capabilities = DeviceCapabilities.of(isDeviceOwner = false)
        val setupStatus = SetupRequirements.evaluate(state, capabilities)
        assertThat(setupStatus.allRequiredGranted).isFalse()
        assertThat(setupStatus.missing).isNotEmpty()
    }

    @Test
    fun adminSubmenu_listsExactlyTheTaskBasedScreens() {
        // T-314: one screen per caregiver task; the integrated-apps screen, the contacts submenu
        // and the separate Notifications entry are gone.
        assertThat(AdminSubmenu.entries.map { it.name }).containsExactly(
            "MAIN",
            "PHONE",
            "EMERGENCY",
            "MESSAGING",
            "CAMERA_PHOTOS",
            "APPS",
            "SOUND",
            "DISPLAY",
            "SECURITY",
            "NOTIFICATION_FILTER",
            "SENSORS",
            "UPDATES",
            "PREMIUM"
        ).inOrder()
    }

    @Test
    fun adminSubmenu_backGoesToTheParent_filterToSecurity_everythingElseToMain() {
        assertThat(AdminSubmenu.MAIN.parent).isNull()
        assertThat(AdminSubmenu.NOTIFICATION_FILTER.parent).isEqualTo(AdminSubmenu.SECURITY)
        AdminSubmenu.entries
            .filter { it != AdminSubmenu.MAIN && it != AdminSubmenu.NOTIFICATION_FILTER }
            .forEach { assertThat(it.parent).isEqualTo(AdminSubmenu.MAIN) }
    }

    @Test
    fun adminSubmenu_titlesAreTheScreensOwnTitles() {
        // R.string directly: a test that reads an Admin*Texts.TITLE_RES constant crashes the
        // Kotlin 2.3.21 unit-test compiler (see T-312).
        val expected = mapOf(
            AdminSubmenu.MAIN to R.string.admin_submenu_main,
            AdminSubmenu.PHONE to R.string.phone_submenu_title,
            AdminSubmenu.EMERGENCY to R.string.emergency_submenu_title,
            AdminSubmenu.MESSAGING to R.string.messaging_submenu_title,
            AdminSubmenu.CAMERA_PHOTOS to R.string.camera_photos_submenu_title,
            AdminSubmenu.APPS to R.string.admin_submenu_apps,
            AdminSubmenu.SOUND to R.string.admin_submenu_sound,
            AdminSubmenu.DISPLAY to R.string.admin_submenu_display,
            AdminSubmenu.SECURITY to R.string.admin_submenu_security,
            AdminSubmenu.NOTIFICATION_FILTER to R.string.admin_notification_filter_title,
            AdminSubmenu.SENSORS to R.string.admin_submenu_sensors,
            AdminSubmenu.UPDATES to R.string.admin_submenu_updates,
            AdminSubmenu.PREMIUM to R.string.admin_submenu_premium
        )
        assertThat(AdminSubmenu.entries.associateWith { it.titleRes }).isEqualTo(expected)
        assertThat(string(R.string.admin_submenu_apps)).isEqualTo("Other apps")
    }

    @Test
    fun pinSecurityManager_persistsSensorTolerances() = runTest {
        pinManager.updateSensorTolerances(
            waveMin = 120,
            waveMax = 1500,
            liftY = 6.0f,
            liftMotion = 2.0f,
            cooldownMs = 2000
        )
        assertThat(pinManager.waveMinMs.first()).isEqualTo(120)
        assertThat(pinManager.waveMaxMs.first()).isEqualTo(1500)
        assertThat(pinManager.liftYMin.first()).isEqualTo(6.0f)
        assertThat(pinManager.liftMotionThreshold.first()).isEqualTo(2.0f)
        assertThat(pinManager.screenOffCooldownMs.first()).isEqualTo(2000)
    }

    @Test
    fun adminHealthBanner_whenHealthy_displaysOkState() {
        composeRule.setContent {
            AdminHealthBanner(
                warningCount = 0,
                isExpanded = false,
                onToggleExpand = {}
            )
        }
        val title = application.getString(org.calmaphone.app.R.string.admin_health_status_title)
        val okText = application.getString(org.calmaphone.app.R.string.admin_health_status_ok)
        composeRule.onNodeWithText(title).assertExists()
        composeRule.onNodeWithText(okText).assertExists()
    }

    @Test
    fun adminHealthBanner_whenWarning_canToggleExpand() {
        var toggled = false
        composeRule.setContent {
            AdminHealthBanner(
                warningCount = 2,
                isExpanded = false,
                onToggleExpand = { toggled = true }
            )
        }
        val title = application.getString(org.calmaphone.app.R.string.admin_health_status_title)
        val showDetails = application.getString(org.calmaphone.app.R.string.admin_health_status_show_details)
        composeRule.onNodeWithText(title).assertExists()
        composeRule.onNodeWithText(showDetails).assertExists()
        composeRule.onNodeWithText(title).performClick()
        assertThat(toggled).isTrue()
    }

    @Test
    fun adminSectionHeader_displaysTitleAndDescription() {
        val title = application.getString(R.string.admin_section_senior_phone)
        val desc = application.getString(R.string.admin_menu_phone_desc)
        composeRule.setContent {
            AdminSectionHeader(
                title = title,
                description = desc
            )
        }
        composeRule.onNodeWithText(title.uppercase()).assertExists()
        composeRule.onNodeWithText(desc).assertExists()
    }

    @Test
    fun adminSettingsHeader_longPressOnVersionBadge_opensDiagnostics() {
        composeRule.setContent {
            AdminSettingsHeader(
                currentSubmenu = AdminSubmenu.MAIN,
                versionName = "9.9",
                versionCode = 99
            )
        }
        val title = application.getString(R.string.admin_last_problems_title)
        composeRule.onNodeWithText(title).assertDoesNotExist()

        composeRule.onNodeWithText("v9.9 (99)").performTouchInput { longClick() }

        composeRule.onNodeWithText(title).assertIsDisplayed()
    }

    @Test
    fun adminSettingsHeader_inSubmenu_hasNoVersionBadge() {
        composeRule.setContent {
            AdminSettingsHeader(
                currentSubmenu = AdminSubmenu.SOUND,
                versionName = "9.9",
                versionCode = 99
            )
        }

        composeRule.onNodeWithText("v9.9 (99)").assertDoesNotExist()
    }

    @Test
    fun adminMainMenu_withFactoryPin_showsNoDefaultPinCardOrDiagnostics() = runTest {
        // A fresh store holds the factory PIN, which used to raise its own warning card.
        assertThat(pinManager.isPinDefaultValue()).isTrue()
        composeRule.setContent {
            AdminMainMenu(
                allPermissionsGranted = false,
                isDeviceOwner = false,
                onNavigateToSubmenu = {},
                onNavigateToPermissions = {}
            )
        }
        val showDetails = application.getString(R.string.admin_health_status_show_details)
        if (composeRule.onAllNodesWithText(showDetails).fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithText(showDetails).performClick()
        }
        composeRule.waitForIdle()

        composeRule.onAllNodesWithText("factory default", substring = true, ignoreCase = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithText("CHANGE PIN NOW").assertCountEquals(0)
        composeRule.onNodeWithText(application.getString(R.string.admin_last_problems_title)).assertDoesNotExist()
    }

    @Test
    fun adminMainMenu_whenStandardMode_hidesSensorsAndUpdatesCards() {
        composeRule.setContent {
            AdminMainMenu(
                allPermissionsGranted = true,
                isDeviceOwner = false,
                onNavigateToSubmenu = {},
                onNavigateToPermissions = {}
            )
        }
        val sensorsTitle = application.getString(org.calmaphone.app.R.string.admin_submenu_sensors)
        val updatesTitle = application.getString(org.calmaphone.app.R.string.admin_submenu_updates)
        composeRule.onNodeWithText(sensorsTitle).assertDoesNotExist()
        composeRule.onNodeWithText(updatesTitle).assertDoesNotExist()
    }

    @Test
    fun adminMainMenu_whenDeviceOwnerMode_showsSensorsAndUpdatesCards() {
        composeRule.setContent {
            AdminMainMenu(
                allPermissionsGranted = true,
                isDeviceOwner = true,
                onNavigateToSubmenu = {},
                onNavigateToPermissions = {}
            )
        }
        val sensorsTitle = application.getString(org.calmaphone.app.R.string.admin_submenu_sensors)
        val updatesTitle = application.getString(org.calmaphone.app.R.string.admin_submenu_updates)
        composeRule.onNodeWithText(sensorsTitle).assertExists()
        // The OTA updater is a kiosk-only feature: the Play distribution ships without it, so its
        // card must not appear there even in Device Owner mode.
        if (org.calmaphone.app.core.policy.Distribution.SELF_UPDATE_SUPPORTED) {
            composeRule.onNodeWithText(updatesTitle).assertExists()
        } else {
            composeRule.onNodeWithText(updatesTitle).assertDoesNotExist()
        }
    }

    @Test
    fun adminMainMenu_showsTheThreeSectionsAndTheirCardsInOrder() {
        composeRule.setContent {
            AdminMainMenu(
                allPermissionsGranted = true,
                isDeviceOwner = false,
                onNavigateToSubmenu = {},
                onNavigateToPermissions = {},
                premiumEnabled = false
            )
        }
        val expectedOrder = listOf(
            string(R.string.admin_section_senior_phone).uppercase(),
            string(R.string.phone_submenu_title),
            string(R.string.emergency_submenu_title),
            string(R.string.messaging_submenu_title),
            string(R.string.camera_photos_submenu_title),
            string(R.string.admin_submenu_apps),
            string(R.string.admin_section_look_and_sound).uppercase(),
            string(R.string.admin_submenu_sound),
            string(R.string.admin_submenu_display),
            string(R.string.admin_section_protection_system).uppercase(),
            string(R.string.admin_submenu_security),
            string(R.string.admin_card_permissions)
        )
        val tops = expectedOrder.map { text ->
            composeRule.onNodeWithText(text).fetchSemanticsNode().positionInRoot.y
        }
        assertThat(tops).isInStrictOrder()
    }

    @Test
    fun adminMainMenu_cardsOpenTheirScreens_andNoneOpensTheNotificationFilter() {
        val opened = mutableListOf<AdminSubmenu>()
        var permissionsOpened = 0
        composeRule.setContent {
            AdminMainMenu(
                allPermissionsGranted = true,
                isDeviceOwner = false,
                onNavigateToSubmenu = { opened += it },
                onNavigateToPermissions = { permissionsOpened++ },
                premiumEnabled = false
            )
        }
        listOf(
            R.string.phone_submenu_title,
            R.string.emergency_submenu_title,
            R.string.messaging_submenu_title,
            R.string.camera_photos_submenu_title,
            R.string.admin_submenu_apps,
            R.string.admin_submenu_sound,
            R.string.admin_submenu_display,
            R.string.admin_submenu_security,
            R.string.admin_card_permissions
        ).forEach { composeRule.onNodeWithText(string(it)).performScrollTo().performClick() }

        assertThat(opened).containsExactly(
            AdminSubmenu.PHONE,
            AdminSubmenu.EMERGENCY,
            AdminSubmenu.MESSAGING,
            AdminSubmenu.CAMERA_PHOTOS,
            AdminSubmenu.APPS,
            AdminSubmenu.SOUND,
            AdminSubmenu.DISPLAY,
            AdminSubmenu.SECURITY
        ).inOrder()
        assertThat(permissionsOpened).isEqualTo(1)
        // The filter is a child of Seguridad, not a card of its own.
        composeRule.onNodeWithText(string(R.string.admin_notification_filter_title)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.admin_notification_filter_desc)).assertDoesNotExist()
    }

    @Test
    fun adminMainMenu_premiumCard_hiddenWhenPremiumIsOff() {
        composeRule.setContent {
            AdminMainMenu(
                allPermissionsGranted = true,
                isDeviceOwner = true,
                onNavigateToSubmenu = {},
                onNavigateToPermissions = {},
                premiumEnabled = false
            )
        }
        composeRule.onNodeWithText(string(R.string.admin_submenu_premium)).assertDoesNotExist()
    }

    @Test
    fun adminMainMenu_premiumCard_shownLastWhenPremiumIsOn() {
        val opened = mutableListOf<AdminSubmenu>()
        composeRule.setContent {
            AdminMainMenu(
                allPermissionsGranted = true,
                isDeviceOwner = false,
                onNavigateToSubmenu = { opened += it },
                onNavigateToPermissions = {},
                premiumEnabled = true
            )
        }
        val premium = composeRule.onNodeWithText(string(R.string.admin_submenu_premium))
        val permissionsTop = composeRule.onNodeWithText(string(R.string.admin_card_permissions))
            .fetchSemanticsNode().positionInRoot.y
        assertThat(premium.fetchSemanticsNode().positionInRoot.y).isGreaterThan(permissionsTop)

        premium.performScrollTo().performClick()
        assertThat(opened).containsExactly(AdminSubmenu.PREMIUM)
    }

    @Test
    fun adminSettingsScreen_backFromTheFilter_returnsToSecurity_thenMain_thenLeaves() {
        var exits = 0
        composeRule.setContent {
            AdminSettingsScreen(
                onNavigateToAppDrawer = {},
                onNavigateToSensorTest = {},
                onNavigateToPermissions = {},
                onNavigateBack = { exits++ },
                premiumEnabled = false
            )
        }
        val securityTitle = string(R.string.admin_submenu_security)
        val filterTitle = string(R.string.admin_notification_filter_title)
        val protectionSection = string(R.string.admin_section_protection_system).uppercase()
        val filterScreenDesc = string(R.string.admin_notification_filter_desc)

        // Main menu -> Seguridad (its title is now the header) -> notification filter.
        composeRule.onNodeWithText(securityTitle).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(protectionSection).assertDoesNotExist()
        composeRule.onNodeWithText(filterTitle).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(filterScreenDesc).assertExists()
        composeRule.onNodeWithText(securityTitle).assertDoesNotExist()

        // Back: the filter returns to Seguridad, not to the main menu.
        composeRule.activity.onBackPressedDispatcher.onBackPressed()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(filterScreenDesc).assertDoesNotExist()
        composeRule.onNodeWithText(securityTitle).assertExists()
        composeRule.onNodeWithText(protectionSection).assertDoesNotExist()
        assertThat(exits).isEqualTo(0)

        // Back: Seguridad returns to the main menu.
        composeRule.activity.onBackPressedDispatcher.onBackPressed()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(protectionSection).assertExists()
        assertThat(exits).isEqualTo(0)

        // Back on the main menu leaves the admin screen.
        composeRule.activity.onBackPressedDispatcher.onBackPressed()
        composeRule.waitForIdle()
        assertThat(exits).isEqualTo(1)
    }

    @Test
    fun adminSettingsScreen_backFromAnotherSubmenu_returnsToMain() {
        var exits = 0
        composeRule.setContent {
            AdminSettingsScreen(
                onNavigateToAppDrawer = {},
                onNavigateToSensorTest = {},
                onNavigateToPermissions = {},
                onNavigateBack = { exits++ },
                premiumEnabled = false
            )
        }
        val protectionSection = string(R.string.admin_section_protection_system).uppercase()
        composeRule.onNodeWithText(string(R.string.camera_photos_submenu_title)).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(protectionSection).assertDoesNotExist()

        composeRule.activity.onBackPressedDispatcher.onBackPressed()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(protectionSection).assertExists()
        assertThat(exits).isEqualTo(0)
    }

    private fun string(id: Int): String = application.getString(id)
}
