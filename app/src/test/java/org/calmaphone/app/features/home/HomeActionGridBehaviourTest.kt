package org.calmaphone.app.features.home

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.data.AppDrawerItem
import org.calmaphone.app.features.home.components.HomeActionGrid
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * L-01: the Home grid is on the design system, so it behaves like the rest of the app.
 *
 * The tiles were plain `clickable(indication = null)` boxes: no press feedback, no haptics, no
 * debounce and no accessibility role, on the surface the senior touches most. Everything
 * `seniorClickable` exists to provide -- most importantly the drag tolerance for an unsteady hand
 * -- stopped at the edge of this grid.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeActionGridBehaviourTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: android.content.Context
        get() = androidx.test.core.app.ApplicationProvider.getApplicationContext()
    private val phoneLabel get() = context.getString(org.calmaphone.app.R.string.home_tile_phone)
    private val sosLabel get() = context.getString(org.calmaphone.app.R.string.home_tile_sos)

    private fun setGrid(
        onPhoneClick: () -> Unit = {},
        onSosClick: () -> Unit = {}
    ) {
        composeRule.setContent {
            Box(modifier = Modifier.height(600.dp)) {
                HomeActionGrid(
                    columns = 2,
                    isCalmaWaEnabled = false,
                    isSmsEnabled = false,
                    isPhoneEnabled = true,
                    isCameraEnabled = false,
                    isSosEnabled = true,
                    onWhatsAppClick = {},
                    onMessagesClick = {},
                    onAppsClick = {},
                    onPhoneClick = onPhoneClick,
                    onCameraClick = {},
                    onSosClick = onSosClick
                )
            }
        }
    }

    @Test
    fun aTileActivatesOnTap() {
        var calls = 0
        setGrid(onPhoneClick = { calls++ })

        composeRule.onNodeWithText(phoneLabel).performTouchInput {
            down(center)
            up()
        }
        composeRule.waitForIdle()

        assertThat(calls).isEqualTo(1)
    }

    /**
     * The tolerance that was missing. A finger that slides off the tile before lifting still
     * counts -- which for a hand that shakes is the difference between the phone working and the
     * phone ignoring you.
     */
    @Test
    fun aTileStillActivatesWhenTheFingerSlidesOff() {
        var calls = 0
        setGrid(onPhoneClick = { calls++ })

        composeRule.onNodeWithText(phoneLabel).performTouchInput {
            down(center)
            moveTo(androidx.compose.ui.geometry.Offset(center.x + 200f, center.y + 200f))
            up()
        }
        composeRule.waitForIdle()

        assertThat(calls).isEqualTo(1)
    }

    /** The SOS tile keeps its gate: a tap must never place an emergency call. */
    @Test
    fun theSosTileIgnoresATap() {
        var sos = 0
        setGrid(onSosClick = { sos++ })

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText(sosLabel).performTouchInput {
            down(center)
            up()
        }
        composeRule.mainClock.advanceTimeBy(5_000)
        composeRule.waitForIdle()

        assertThat(sos).isEqualTo(0)
    }

    @Test
    fun theSosTileActivatesOnASustainedPress() {
        var sos = 0
        setGrid(onSosClick = { sos++ })

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText(sosLabel).performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(2_500)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(sosLabel).performTouchInput { up() }
        composeRule.waitForIdle()

        assertThat(sos).isEqualTo(1)
    }

    // --- I-18: external dialer resolution -------------------------------------------------------

    /**
     * I-18 (1e71769c): with the internal phone app off, Home used to pick an external dialer
     * fallback purely by matching words in the package name / label (three languages). It now
     * prefers whichever app actually answers `ACTION_DIAL`, keeping the word match only as a
     * fallback. Both candidates below would match the OLD word heuristic (their package names
     * contain "call"/"dialer"), and the word-matching one is listed FIRST -- so only the fix
     * picks the one that truly resolves `ACTION_DIAL`.
     */
    @Test
    fun i18_externalDialerFallback_prefersTheAppThatAnswersActionDial() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val resolveInfo = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = "com.other.truedialer"
                name = "com.other.truedialer.DialActivity"
                applicationInfo = ApplicationInfo().apply {
                    this.packageName = "com.other.truedialer"
                }
            }
        }
        shadowOf(context.packageManager).addResolveInfoForIntent(Intent(Intent.ACTION_DIAL), resolveInfo)

        val wordMatchOnly = AppDrawerItem(
            label = "CallKeeper",
            packageName = "com.wordmatch.caller",
            activityName = "com.wordmatch.caller.Main"
        )
        val trueDialer = AppDrawerItem(
            label = "Truly Dialer",
            packageName = "com.other.truedialer",
            activityName = "com.other.truedialer.DialActivity"
        )

        var openedApp: AppDrawerItem? = null
        composeRule.setContent {
            Box(modifier = Modifier.height(600.dp)) {
                HomeActionGrid(
                    columns = 2,
                    isCalmaWaEnabled = false,
                    isSmsEnabled = false,
                    isPhoneEnabled = false,
                    isCameraEnabled = false,
                    isSosEnabled = false,
                    favoriteApps = listOf(wordMatchOnly, trueDialer),
                    onWhatsAppClick = {},
                    onMessagesClick = {},
                    onAppsClick = {},
                    onPhoneClick = {},
                    onCameraClick = {},
                    onOpenExternalApp = { openedApp = it },
                    onSosClick = {}
                )
            }
        }

        composeRule.onNodeWithText("Truly Dialer").assertExists()
        composeRule.onNodeWithText("Truly Dialer").performTouchInput {
            down(center)
            up()
        }
        composeRule.waitForIdle()

        assertThat(openedApp?.packageName).isEqualTo("com.other.truedialer")
    }

    // --- Unread counter on the Messages tile ---------------------------------------------------

    private fun setGridWithSms(unread: Int) {
        composeRule.setContent {
            Box(modifier = Modifier.height(600.dp)) {
                HomeActionGrid(
                    columns = 2,
                    isCalmaWaEnabled = false,
                    isSmsEnabled = true,
                    isPhoneEnabled = true,
                    isCameraEnabled = false,
                    isSosEnabled = false,
                    unreadMessageCount = unread,
                    onWhatsAppClick = {},
                    onMessagesClick = {},
                    onAppsClick = {},
                    onPhoneClick = {},
                    onCameraClick = {},
                    onSosClick = {}
                )
            }
        }
    }

    /** The senior looks at the button, not at the feed card above it. */
    @Test
    fun theMessagesTileShowsHowManyAreUnread() {
        setGridWithSms(unread = 3)

        composeRule.onNodeWithText("3").assertExists()
        composeRule.onNodeWithContentDescription("3 new messages").assertExists()
    }

    @Test
    fun theMessagesTileHasNoCounterWhenNothingIsUnread() {
        setGridWithSms(unread = 0)

        composeRule.onNodeWithContentDescription("new message", substring = true).assertDoesNotExist()
    }

    @Test
    fun aLargeUnreadCountIsCapped() {
        setGridWithSms(unread = 250)

        composeRule.onNodeWithText("99+").assertExists()
    }
}
