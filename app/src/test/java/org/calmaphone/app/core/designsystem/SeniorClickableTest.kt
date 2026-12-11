package org.calmaphone.app.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * D-01: the drag tolerance this modifier exists for must actually work.
 *
 * seniorClickable used waitForUpOrCancellation(), which cancels as soon as the pointer leaves the
 * element's bounds -- exactly the gesture a senior with an unsteady hand makes. The documented
 * "press inside, drift outside, release, still fires" behaviour never happened, and the button
 * read as broken.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SeniorClickableTest {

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

    private fun setButton(enabled: Boolean = true, onClick: () -> Unit) {
        composeRule.setContent {
            Box(
                modifier = Modifier
                    .testTag("button")
                    .size(120.dp)
                    .background(Color.Blue)
                    .seniorClickable(enabled = enabled, hapticFeedback = false, onClick = onClick)
            )
        }
    }

    @Test
    fun releasingOutsideTheBoundsStillClicks() {
        var clicks = 0
        setButton { clicks++ }

        composeRule.onNodeWithTag("button").performTouchInput {
            down(center)
            moveTo(Offset(center.x + 500f, center.y + 500f))
            up()
        }
        composeRule.waitForIdle()

        assertThat(clicks).isEqualTo(1)
    }

    @Test
    fun aPlainTapClicksOnce() {
        var clicks = 0
        setButton { clicks++ }

        composeRule.onNodeWithTag("button").performTouchInput {
            down(center)
            up()
        }
        composeRule.waitForIdle()

        assertThat(clicks).isEqualTo(1)
    }

    /** Tremor protection: T-215 shortened it for keypad keys only. Every other control keeps it. */
    @Test
    fun aSecondTapWithinTheDebounceIsTheSamePress() {
        var clicks = 0
        setButton { clicks++ }

        composeRule.onNodeWithTag("button").performTouchInput {
            down(center)
            advanceEventTime(40)
            up()
            advanceEventTime(150)
            down(center)
            advanceEventTime(40)
            up()
        }
        composeRule.waitForIdle()

        assertThat(clicks).isEqualTo(1)
    }

    @Test
    fun aTapAfterTheDebounceIsANewPress() {
        var clicks = 0
        setButton { clicks++ }

        composeRule.onNodeWithTag("button").performTouchInput {
            down(center)
            advanceEventTime(40)
            up()
            advanceEventTime(SENIOR_DEBOUNCE_MS)
            down(center)
            advanceEventTime(40)
            up()
        }
        composeRule.waitForIdle()

        assertThat(clicks).isEqualTo(2)
    }

    @Test
    fun disabledButtonDoesNotClick() {
        var clicks = 0
        setButton(enabled = false) { clicks++ }

        composeRule.onNodeWithTag("button").performTouchInput {
            down(center)
            up()
        }
        composeRule.waitForIdle()

        assertThat(clicks).isEqualTo(0)
    }

    /**
     * The one cancellation that must survive: a scrollable parent claiming the drag. Scrolling a
     * contact list past a tile must never place a call.
     */
    @Test
    fun scrollingTheParentDoesNotClick() {
        var clicks = 0
        composeRule.setContent {
            Column(modifier = Modifier.size(200.dp).verticalScroll(rememberScrollState())) {
                Box(
                    modifier = Modifier
                        .testTag("button")
                        .size(200.dp)
                        .background(Color.Blue)
                        .seniorClickable(hapticFeedback = false) { clicks++ }
                )
                Box(modifier = Modifier.size(200.dp).height(600.dp).background(Color.Red))
            }
        }

        composeRule.onNodeWithTag("button").performTouchInput {
            down(center)
            moveTo(Offset(center.x, center.y - 300f))
            up()
        }
        composeRule.waitForIdle()

        assertThat(clicks).isEqualTo(0)
    }

    @Test
    fun holdingPastLongPressTimeoutTriggersLongClickAndNotNormalClick() {
        var clicks = 0
        var longClicks = 0
        composeRule.setContent {
            Box(
                modifier = Modifier
                    .testTag("button")
                    .size(120.dp)
                    .background(Color.Blue)
                    .seniorClickable(
                        enabled = true,
                        hapticFeedback = false,
                        onLongClick = { longClicks++ },
                        onClick = { clicks++ }
                    )
            )
        }

        composeRule.onNodeWithTag("button").performTouchInput {
            down(center)
            advanceEventTime(800)
            up()
        }
        composeRule.waitForIdle()

        assertThat(longClicks).isEqualTo(1)
        assertThat(clicks).isEqualTo(0)
    }

    @Test
    fun clickingButton_whenSoundEnabled_playsClickSound() {
        SeniorSoundPlayer.isEnabled = true
        SeniorSoundPlayer.isCallActive = false
        var clicks = 0
        setButton { clicks++ }

        composeRule.onNodeWithTag("button").performTouchInput {
            down(center)
            up()
        }
        composeRule.waitForIdle()

        assertThat(clicks).isEqualTo(1)
        assertThat(SeniorSoundPlayer.playCountForTesting).isEqualTo(1)
    }

    @Test
    fun clickingButton_whenSoundDisabled_isSilent() {
        SeniorSoundPlayer.isEnabled = false
        SeniorSoundPlayer.isCallActive = false
        var clicks = 0
        setButton { clicks++ }

        composeRule.onNodeWithTag("button").performTouchInput {
            down(center)
            up()
        }
        composeRule.waitForIdle()

        assertThat(clicks).isEqualTo(1)
        assertThat(SeniorSoundPlayer.playCountForTesting).isEqualTo(0)
    }

    @Test
    fun clickingButton_whenCallActive_isSilent() {
        SeniorSoundPlayer.isEnabled = true
        SeniorSoundPlayer.isCallActive = true
        var clicks = 0
        setButton { clicks++ }

        composeRule.onNodeWithTag("button").performTouchInput {
            down(center)
            up()
        }
        composeRule.waitForIdle()

        assertThat(clicks).isEqualTo(1)
        assertThat(SeniorSoundPlayer.playCountForTesting).isEqualTo(0)
    }

    @Test
    fun clickingButton_whenSoundFeedbackFalse_isSilent() {
        SeniorSoundPlayer.isEnabled = true
        SeniorSoundPlayer.isCallActive = false
        var clicks = 0
        composeRule.setContent {
            Box(
                modifier = Modifier
                    .testTag("button")
                    .size(120.dp)
                    .background(Color.Blue)
                    .seniorClickable(
                        hapticFeedback = false,
                        soundFeedback = false,
                        onClick = { clicks++ }
                    )
            )
        }

        composeRule.onNodeWithTag("button").performTouchInput {
            down(center)
            up()
        }
        composeRule.waitForIdle()

        assertThat(clicks).isEqualTo(1)
        assertThat(SeniorSoundPlayer.playCountForTesting).isEqualTo(0)
    }
}
