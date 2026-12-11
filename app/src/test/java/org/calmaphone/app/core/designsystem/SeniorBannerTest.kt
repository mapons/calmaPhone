package org.calmaphone.app.core.designsystem

import android.content.Context
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.tts.SeniorTtsManager
import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SeniorBannerTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val mockTtsManager = mockk<SeniorTtsManager>(relaxed = true)

    @Before
    fun setUp() {
        SeniorBannerBus.resetForTesting()
    }

    @After
    fun tearDown() {
        SeniorBannerBus.resetForTesting()
    }

    @Test
    fun bannerCard_displaysTextAndDismissesOnTap() {
        var dismissed = false
        composeRule.setContent {
            SeniorBannerCard(
                message = SeniorBannerMessage(
                    message = "Photo saved successfully",
                    style = SeniorBannerStyle.Success
                ),
                onDismiss = { dismissed = true }
            )
        }

        composeRule.onNodeWithText("Photo saved successfully").assertIsDisplayed()
        composeRule.onNodeWithTag("senior_banner_card").performClick()
        assertThat(dismissed).isTrue()
    }

    @Test
    fun hostState_sequentialQueueingAndDuration() = runTest {
        val state = SeniorBannerHostState(
            ttsManager = mockTtsManager,
            isTtsEnabled = { false }
        )

        state.enqueue(
            SeniorBannerMessage(
                message = "First message",
                durationMillis = 1000L
            ),
            this
        )
        state.enqueue(
            SeniorBannerMessage(
                message = "Second message",
                durationMillis = 1000L
            ),
            this
        )

        testScheduler.advanceTimeBy(50L)
        assertThat(state.currentBanner?.message).isEqualTo("First message")

        testScheduler.advanceTimeBy(1200L)
        assertThat(state.currentBanner?.message).isEqualTo("Second message")

        testScheduler.advanceTimeBy(1200L)
        assertThat(state.currentBanner).isNull()
    }

    @Test
    fun hostState_tapDismissAdvancesQueueImmediately() = runTest {
        val state = SeniorBannerHostState(
            ttsManager = mockTtsManager,
            isTtsEnabled = { false }
        )

        state.enqueue(
            SeniorBannerMessage(
                message = "First message",
                durationMillis = 5000L
            ),
            this
        )
        state.enqueue(
            SeniorBannerMessage(
                message = "Second message",
                durationMillis = 5000L
            ),
            this
        )

        testScheduler.advanceTimeBy(50L)
        assertThat(state.currentBanner?.message).isEqualTo("First message")

        state.dismissCurrent()
        testScheduler.advanceTimeBy(250L)
        assertThat(state.currentBanner?.message).isEqualTo("Second message")
    }

    @Test
    fun hostState_speaksWithTtsWhenEnabled() = runTest {
        val state = SeniorBannerHostState(
            ttsManager = mockTtsManager,
            isTtsEnabled = { true }
        )

        state.enqueue(
            SeniorBannerMessage(
                message = "Read this aloud",
                durationMillis = 500L
            ),
            this
        )

        testScheduler.advanceTimeBy(50L)
        verify(exactly = 1) { mockTtsManager.speak("Read this aloud") }
    }

    @Test
    fun hostState_doesNotSpeakWithTtsWhenDisabled() = runTest {
        val state = SeniorBannerHostState(
            ttsManager = mockTtsManager,
            isTtsEnabled = { false }
        )

        state.enqueue(
            SeniorBannerMessage(
                message = "Do not read this",
                durationMillis = 500L
            ),
            this
        )

        testScheduler.advanceTimeBy(50L)
        verify(exactly = 0) { mockTtsManager.speak(any()) }
    }

    @Test
    fun contextShowSeniorBanner_postsToBus() {
        context.showSeniorBanner("Context banner message")
        assertThat(SeniorBannerBus.lastPostedMessage?.message).isEqualTo("Context banner message")
    }

    @Test
    fun hostComposable_displaysBannerFromBus() {
        val state = SeniorBannerHostState()
        composeRule.setContent {
            SeniorBannerHost(state = state)
        }

        SeniorBannerBus.post("Banner from bus")
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Banner from bus").assertIsDisplayed()
    }

    /** T-214 (P-07): a bottom banner is laid out at the bottom edge of the host, not the top. */
    @Test
    fun hostComposable_placesBottomBannersAtTheBottom() {
        val state = SeniorBannerHostState()
        composeRule.setContent {
            SeniorBannerHost(state = state, modifier = Modifier.fillMaxSize())
        }

        SeniorBannerBus.post("Bottom hint", placement = SeniorBannerPlacement.Bottom)
        composeRule.waitForIdle()

        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val card = composeRule.onNodeWithText("Bottom hint").getUnclippedBoundsInRoot()
        assertThat(card.top.value).isGreaterThan((root.bottom.value - root.top.value) / 2)
    }
}
