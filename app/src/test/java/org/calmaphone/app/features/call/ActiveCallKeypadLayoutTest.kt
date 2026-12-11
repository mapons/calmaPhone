package org.calmaphone.app.features.call

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.core.telephony.model.ActiveCallState
import org.calmaphone.app.core.theme.CalmaLauncherTheme
import org.calmaphone.app.core.theme.TouchTarget
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * T-316: with the in-call keypad open ("TECLADO") the 380dp keypad plus the header and the action
 * buttons did not fit a 360x640dp phone at font scale 1.30, and the column squeezed HANG UP to
 * 66dp. HANG UP is the one control that must always be a full-size, reachable target, so the
 * upper area (header + photo or keypad) now gives way first.
 *
 * Runs on a small phone in Spanish with native graphics so text is measured with real Roboto
 * metrics (the default LEGACY mode reports synthetic widths), as in `SeniorFontScaleWrappingTest`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ActiveCallKeypadLayoutTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Composable
    private fun AtFontScale(fontScale: Float, content: @Composable () -> Unit) {
        val system = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(system.density, fontScale)) {
            CalmaLauncherTheme(content = content)
        }
    }

    private fun openOngoingCallWithKeypad(fontScale: Float, speakerToggle: Boolean = false) {
        composeRule.setContent {
            AtFontScale(fontScale) {
                ActiveCallScreen(
                    callState = ActiveCallState.Ongoing(contactName = "Maria Garcia", contactNumber = "+34600123456"),
                    userCanToggleHandsfree = speakerToggle,
                    onAnswerCall = {},
                    onHangupCall = {}
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.call_keypad_show)).performClick()
        composeRule.waitForIdle()
    }

    private fun bounds(text: String): DpRect =
        composeRule.onNodeWithText(text).getUnclippedBoundsInRoot()

    /**
     * The whole keypad fits above the buttons without scrolling. Its last row is "* 0 #": the
     * in-call keypad has no delete key (T-216).
     */
    private fun assertKeypadNeedsNoScrolling() {
        val lastRow = bounds("0")
        val keypadToggle = bounds(context.getString(R.string.call_keypad_hide))
        println("T-316 keypad bottom ${lastRow.bottom.value}, toggle top ${keypadToggle.top.value}")
        assertThat(lastRow.bottom.value).isAtMost(keypadToggle.top.value)
        composeRule.onNodeWithContentDescription(context.getString(R.string.cd_keypad_delete)).assertDoesNotExist()
    }

    private fun assertHangUpIntactAndKeysEqual(label: String) {
        val hangUp = bounds(context.getString(R.string.call_hangup).uppercase())
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val hangUpHeight = (hangUp.bottom - hangUp.top).value
        val keyHeights = KEYPAD_DIGITS.map { bounds(it).let { b -> (b.bottom - b.top).value } }
        println(
            "T-316 $label: HANG UP ${hangUp.top.value}-${hangUp.bottom.value} (${hangUpHeight}dp) " +
                "root ${root.top.value}-${root.bottom.value}; keys min ${keyHeights.min()} max ${keyHeights.max()}"
        )

        assertThat(hangUpHeight).isAtLeast(HANG_UP_MIN_DP)
        assertThat(hangUp.top.value).isAtLeast(root.top.value)
        assertThat(hangUp.bottom.value).isAtMost(root.bottom.value)
        assertThat(keyHeights.max() - keyHeights.min()).isAtMost(0.5f)
        assertThat(keyHeights.min()).isAtLeast(TouchTarget.comfortable.value)
    }

    @Test
    @Config(qualifiers = SMALL_PHONE_ES)
    fun keypadOpen_hangUpKeepsItsMinimum_atFontScale1_30() {
        openOngoingCallWithKeypad(fontScale = 1.30f)
        assertHangUpIntactAndKeysEqual("1.30")
        assertKeypadNeedsNoScrolling()
    }

    @Test
    @Config(qualifiers = SMALL_PHONE_ES)
    fun keypadOpen_hangUpKeepsItsMinimum_atFontScale1_00() {
        openOngoingCallWithKeypad(fontScale = 1.00f)
        assertHangUpIntactAndKeysEqual("1.00")
        assertKeypadNeedsNoScrolling()
    }

    @Test
    @Config(qualifiers = SMALL_PHONE_ES)
    fun keypadOpenWithSpeakerButton_hangUpKeepsItsMinimum_atFontScale1_30() {
        // The tightest case: the speaker button adds another 72dp under the keypad.
        openOngoingCallWithKeypad(fontScale = 1.30f, speakerToggle = true)
        assertHangUpIntactAndKeysEqual("1.30 + speaker")
    }

    @Test
    @Config(qualifiers = SHORT_PHONE_ES)
    fun keypadOpen_hangUpKeepsItsMinimum_onAShortScreen() {
        openOngoingCallWithKeypad(fontScale = 1.30f, speakerToggle = true)
        assertHangUpIntactAndKeysEqual("1.30 + speaker, 480dp high")
    }

    private fun assertButton(label: String, minimumDp: Float): DpRect {
        val b = bounds(label)
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        println("T-316 $label: ${b.top.value}-${b.bottom.value} (${(b.bottom - b.top).value}dp)")
        assertThat((b.bottom - b.top).value).isAtLeast(minimumDp)
        assertThat(b.top.value).isAtLeast(root.top.value)
        assertThat(b.bottom.value).isAtMost(root.bottom.value)
        return b
    }

    @Test
    @Config(qualifiers = SMALL_PHONE_ES)
    fun ongoingWithoutKeypad_hangUpKeepsItsLayout_atFontScale1_30() {
        composeRule.setContent {
            AtFontScale(1.30f) {
                ActiveCallScreen(
                    callState = ActiveCallState.Ongoing(contactName = "Maria Garcia", contactNumber = "+34600123456"),
                    onAnswerCall = {},
                    onHangupCall = {}
                )
            }
        }
        // Measured by T-303 before this change: 516-596dp.
        val hangUp = assertButton(context.getString(R.string.call_hangup).uppercase(), HANG_UP_MIN_DP)
        assertThat(hangUp.top.value).isWithin(0.5f).of(516f)
        assertThat(hangUp.bottom.value).isWithin(0.5f).of(596f)
    }

    @Test
    @Config(qualifiers = SMALL_PHONE_ES)
    fun ringing_answerAndDeclineKeepTheirLayout_atFontScale1_30() {
        composeRule.setContent {
            AtFontScale(1.30f) {
                ActiveCallScreen(
                    callState = ActiveCallState.Ringing(callerName = "Maria Garcia", callerNumber = "+34600123456"),
                    onAnswerCall = {},
                    onHangupCall = {}
                )
            }
        }
        // Measured by T-303 before this change: ANSWER 414-510dp, DECLINE 526-590dp.
        val answer = assertButton(context.getString(R.string.call_answer).uppercase(), TouchTarget.hero.value)
        val decline = assertButton(context.getString(R.string.call_decline).uppercase(), TouchTarget.comfortable.value)
        assertThat(answer.top.value).isWithin(0.5f).of(414f)
        assertThat(answer.bottom.value).isWithin(0.5f).of(510f)
        assertThat(decline.top.value).isWithin(0.5f).of(526f)
        assertThat(decline.bottom.value).isWithin(0.5f).of(590f)
    }

    private companion object {
        /** A small phone: 720x1280 px at xhdpi, in the owner's language. */
        const val SMALL_PHONE_ES = "es-w360dp-h640dp-xhdpi"

        /** A short screen (split view or a very small handset). */
        const val SHORT_PHONE_ES = "es-w360dp-h480dp-xhdpi"

        const val HANG_UP_MIN_DP = 80f

        val KEYPAD_DIGITS = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#")
    }
}
