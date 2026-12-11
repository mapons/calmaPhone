package org.calmaphone.app.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Keypad3DTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun setUp() {
        SeniorSoundPlayer.resetForTesting(enabled = true, callActive = false)
    }

    @After
    fun tearDown() {
        SeniorSoundPlayer.resetForTesting(enabled = true, callActive = false)
    }

    @Test
    fun tappingDigitCallsOnDigitClick() {
        val digits = mutableListOf<String>()
        composeRule.setContent {
            Keypad3D(
                onDigitClick = { digits.add(it) },
                onDeleteClick = {}
            )
        }

        composeRule.onNodeWithText("7").performClick()
        assertThat(digits).containsExactly("7")
    }

    /** T-215 (P-17): "00" on the dial pad, a PIN like 1100. At 300 ms the second digit was lost. */
    @Test
    fun aDigitTappedTwiceQuicklyIsEnteredTwice() {
        val digits = mutableListOf<String>()
        composeRule.setContent {
            Keypad3D(onDigitClick = { digits.add(it) }, onDeleteClick = {})
        }

        composeRule.onNodeWithText("7").performTouchInput {
            down(center)
            advanceEventTime(40)
            up()
            advanceEventTime(110)
            down(center)
            advanceEventTime(40)
            up()
        }
        composeRule.waitForIdle()

        assertThat(digits).containsExactly("7", "7")
    }

    /** The tremor protection the keys keep: a finger bouncing on the glass is one press. */
    @Test
    fun aBounceOnTheSameKeyIsEnteredOnce() {
        val digits = mutableListOf<String>()
        composeRule.setContent {
            Keypad3D(onDigitClick = { digits.add(it) }, onDeleteClick = {})
        }

        composeRule.onNodeWithText("7").performTouchInput {
            down(center)
            advanceEventTime(30)
            up()
            advanceEventTime(30)
            down(center)
            advanceEventTime(30)
            up()
        }
        composeRule.waitForIdle()

        assertThat(digits).containsExactly("7")
    }

    /**
     * T-216 K-01: on a 320x640 phone the PIN pad gets ~315 dp. Five rows of 68 dp pushed the
     * delete and OK row off the screen.
     */
    @Test
    fun keysShrinkToFitAShortScreenButNotBelowATouchTarget() {
        composeRule.setContent {
            Box(modifier = Modifier.testTag("area").size(width = 320.dp, height = 315.dp)) {
                Keypad3D(onDigitClick = {}, onDeleteClick = {}, digitsOnly = true)
            }
        }

        val area = composeRule.onNodeWithTag("area").getUnclippedBoundsInRoot()
        val delete = composeRule.onNodeWithContentDescription(deleteLabel).getUnclippedBoundsInRoot()
        assertThat(delete.bottom).isAtMost(area.bottom)
        assertThat(delete.bottom - delete.top).isAtLeast(48.dp)
    }

    @Test
    fun keysKeepTheirFullSizeWhenThereIsRoom() {
        composeRule.setContent {
            Box(modifier = Modifier.size(width = 320.dp, height = 600.dp)) {
                Keypad3D(onDigitClick = {}, onDeleteClick = {}, digitsOnly = true)
            }
        }

        val delete = composeRule.onNodeWithContentDescription(deleteLabel).getUnclippedBoundsInRoot()
        assertThat(delete.bottom - delete.top).isEqualTo(68.dp)
    }

    /** T-216 K-02: a tone once sent cannot be deleted; the in-call keypad has no delete key. */
    @Test
    fun withoutDeleteThereIsNoDeleteKey() {
        composeRule.setContent {
            Keypad3D(onDigitClick = {}, onDeleteClick = {}, showDelete = false)
        }

        composeRule.onNodeWithText("0").assertExists()
        composeRule.onNodeWithContentDescription(deleteLabel).assertDoesNotExist()
    }

    private val deleteLabel: String
        get() = ApplicationProvider.getApplicationContext<android.content.Context>()
            .getString(org.calmaphone.app.R.string.cd_keypad_delete)

    @Test
    fun longPressingZeroInputsPlusSignForInternationalDialing() {
        val digits = mutableListOf<String>()
        composeRule.setContent {
            Keypad3D(
                onDigitClick = { digits.add(it) },
                onDeleteClick = {}
            )
        }

        composeRule.onNodeWithText("0").performTouchInput {
            down(center)
            advanceEventTime(800)
            up()
        }
        composeRule.waitForIdle()

        assertThat(digits).containsExactly("+")
    }

    @Test
    fun keypadWithPlayTonesFalse_isSilentOnDigitClick() {
        SeniorSoundPlayer.isEnabled = true
        SeniorSoundPlayer.isCallActive = false

        composeRule.setContent {
            Keypad3D(
                playTones = false, // default in AdminPinScreen for privacy
                onDigitClick = {},
                onDeleteClick = {}
            )
        }

        composeRule.onNodeWithText("5").performClick()
        composeRule.waitForIdle()

        assertThat(SeniorSoundPlayer.playCountForTesting).isEqualTo(0)
    }

    @Test
    fun keypadWithPlayTonesTrue_playsSoundOnDigitClick() {
        SeniorSoundPlayer.isEnabled = true
        SeniorSoundPlayer.isCallActive = false

        composeRule.setContent {
            Keypad3D(
                playTones = true, // used in dialer
                onDigitClick = {},
                onDeleteClick = {}
            )
        }

        composeRule.onNodeWithText("5").performClick()
        composeRule.waitForIdle()

        assertThat(SeniorSoundPlayer.playCountForTesting).isEqualTo(1)
    }
}
