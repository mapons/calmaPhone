package org.calmaphone.app.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * D-02: the gate must activate only when the finger is held for the full duration.
 *
 * It used to read `withTimeoutOrNull(hold) { waitForUpOrCancellation() }` and treat null as
 * "held". Null came back from the timeout AND from a CANCELLED gesture, so dragging off the
 * control fired the action instantly -- on the SOS tile, that is an emergency call placed by a
 * swipe.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LongPressGateTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val holdMillis = 1_000L

    private fun setGate(onActivated: () -> Unit) {
        composeRule.setContent {
            Box(
                modifier = Modifier
                    .testTag("gate")
                    .size(200.dp)
                    .background(Color.Gray)
                    .longPressGate(holdMillis = holdMillis, onActivated = onActivated)
            )
        }
    }

    @Test
    fun draggingOutOfBoundsDoesNotActivate() {
        var activations = 0
        setGate { activations++ }

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag("gate").performTouchInput {
            down(center)
            // Well outside the 200dp box: the gesture is cancelled, not held.
            moveTo(Offset(center.x + 4000f, center.y + 4000f))
        }
        composeRule.mainClock.advanceTimeBy(holdMillis * 3)
        composeRule.waitForIdle()

        assertThat(activations).isEqualTo(0)
    }

    @Test
    fun releasingBeforeTheHoldCompletesDoesNotActivate() {
        var activations = 0
        setGate { activations++ }

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag("gate").performTouchInput {
            down(center)
            up()
        }
        composeRule.mainClock.advanceTimeBy(holdMillis * 3)
        composeRule.waitForIdle()

        assertThat(activations).isEqualTo(0)
    }

    @Test
    fun holdingForTheFullDurationActivatesExactlyOnce() {
        var activations = 0
        setGate { activations++ }

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag("gate").performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(holdMillis + 200)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gate").performTouchInput { up() }
        composeRule.waitForIdle()

        assertThat(activations).isEqualTo(1)
    }

    @Test
    fun progressReachesFullAndActivates() {
        var activations = 0
        val recordedProgress = mutableListOf<Float>()

        composeRule.setContent {
            Box(
                modifier = Modifier
                    .testTag("gate")
                    .size(200.dp)
                    .background(Color.Gray)
                    .longPressGate(
                        holdMillis = holdMillis,
                        onProgress = { recordedProgress.add(it) },
                        onActivated = { activations++ }
                    )
            )
        }

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag("gate").performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(holdMillis + 200)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gate").performTouchInput { up() }
        composeRule.waitForIdle()

        assertThat(activations).isEqualTo(1)
        assertThat(recordedProgress).isNotEmpty()
        assertThat(recordedProgress.last()).isEqualTo(0f)
        assertThat(recordedProgress.any { it >= 1f }).isTrue()
    }

    @Test
    fun releaseAt50PercentDoesNotActivateAndResetsProgressAndShowsHint() {
        var activations = 0
        val recordedProgress = mutableListOf<Float>()
        val customHint = "Hold longer to activate"

        composeRule.setContent {
            Box(
                modifier = Modifier
                    .testTag("gate")
                    .size(200.dp)
                    .background(Color.Gray)
                    .longPressGate(
                        holdMillis = holdMillis,
                        hintText = customHint,
                        onProgress = { recordedProgress.add(it) },
                        onActivated = { activations++ }
                    )
            )
        }

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag("gate").performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(holdMillis / 2)
        composeRule.waitForIdle()

        val intermediateProgress = recordedProgress.lastOrNull() ?: 0f
        assertThat(intermediateProgress).isGreaterThan(0f)
        assertThat(intermediateProgress).isLessThan(1f)

        composeRule.onNodeWithTag("gate").performTouchInput { up() }
        composeRule.waitForIdle()

        assertThat(activations).isEqualTo(0)
        assertThat(recordedProgress.last()).isEqualTo(0f)
        assertThat(SeniorBannerBus.lastPostedMessage?.message).isEqualTo(customHint)
        // T-214 (P-07): the gate sits at the top of the window, so its hint goes to the bottom.
        assertThat(SeniorBannerBus.lastPostedMessage?.placement).isEqualTo(SeniorBannerPlacement.Bottom)
    }
}

