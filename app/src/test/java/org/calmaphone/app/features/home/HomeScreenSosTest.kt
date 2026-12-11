package org.calmaphone.app.features.home

import android.content.Context
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.core.data.EmergencyContact
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.dataStore
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * B-11 (e0afa1b0): the SOS tile built a raw `ACTION_CALL` intent by hand, so with `CALL_PHONE`
 * missing -- and for an emergency number, which Android forbids third-party `ACTION_CALL` for
 * outright -- the senior got a toast and no dialer. SOS now goes through
 * [org.calmaphone.app.core.telephony.CallHelper.placeCall], the hardened path used everywhere
 * else calls are placed.
 *
 * This is pinned on an EMERGENCY number specifically: it is the one case where the old and new
 * code provably diverge under Robolectric's permissive `startActivity` (which does not itself
 * enforce the CALL_PHONE permission the way a real device does). The old code always fired
 * `ACTION_CALL`; the new path recognises the emergency number and skips straight to
 * `ACTION_DIAL`, per `CallHelper`'s documented contract.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeScreenSosTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val emergencyNumber = "112"

    @Before
    fun setUp() {
        runBlocking {
            context.dataStore.edit { it.clear() }
            context.dataStore.edit { prefs ->
                SettingsCatalog.USER_IDENTITY_CONTACTS.write(
                    prefs,
                    EmergencyContact.listToJson(
                        listOf(EmergencyContact(name = "Family", relationship = "daughter", phoneNumber = emergencyNumber))
                    )
                )
            }
        }
    }

    /** T-306: with the caregiver switch off the tile is absent even though a contact exists. */
    @Test
    fun t306_sosSwitchedOff_tileIsAbsent() {
        runBlocking {
            context.dataStore.edit { prefs -> SettingsCatalog.SOS_BUTTON_ENABLED.write(prefs, false) }
        }
        composeRule.setContent {
            HomeScreen(
                onNavigateToMessages = {},
                onNavigateToAdminPin = {}
            )
        }

        val sosLabel = context.getString(R.string.home_tile_sos)
        // Another tile proves the grid rendered before asserting the SOS tile's absence.
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(context.getString(R.string.home_tile_phone))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        assertThat(composeRule.onAllNodesWithText(sosLabel).fetchSemanticsNodes()).isEmpty()
    }

    @Test
    fun b11_sosHold_placesCallThroughTheHardenedPath_notARawActionCall() {
        composeRule.setContent {
            HomeScreen(
                onNavigateToMessages = {},
                onNavigateToAdminPin = {}
            )
        }

        val sosLabel = context.getString(R.string.home_tile_sos)
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(sosLabel).fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText(sosLabel).performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(2_500)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(sosLabel).performTouchInput { up() }
        composeRule.waitForIdle()

        val started = shadowOf(composeRule.activity).nextStartedActivity
        assertThat(started).isNotNull()
        // The old raw-Intent code always used ACTION_CALL, including for emergency numbers
        // (which the platform forbids for third-party ACTION_CALL). CallHelper recognises the
        // emergency number and skips straight to ACTION_DIAL instead.
        assertThat(started!!.action).isEqualTo(Intent.ACTION_DIAL)
        assertThat(started.data?.schemeSpecificPart).isEqualTo(emergencyNumber)
    }
}
