package org.calmaphone.app.features.calmawa.ui.components

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToString
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecordAudioModalTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @org.junit.Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<org.calmaphone.app.CalmaLauncherApp>()
        kotlinx.coroutines.runBlocking {
            app.container.featureStateManager.markPermissionRequested("perm_record_audio", false)
            app.container.featureStateManager.markPermissionPermanentlyDenied("perm_record_audio", false)
        }
    }

    @Test
    fun idleState_rendersContactNameAndTapToStart() {
        var dismissed = false

        composeRule.setContent {
            RecordAudioModal(
                contactName = "Abuela Rosa",
                isRecording = false,
                recordingDurationSeconds = 0,
                amplitudes = emptyList(),
                recordedFile = null,
                onStartRecording = {},
                onStopRecording = {},
                onCancelRecording = {},
                onSendAudio = {},
                onDismiss = { dismissed = true }
            )
        }

        val tapToStart = context.getString(R.string.record_audio_tap_to_start)
        val recordAudioBtn = context.getString(R.string.calma_wa_btn_record_audio)
        val closeDesc = context.getString(R.string.close_action)

        composeRule.onNodeWithText("Abuela Rosa").assertExists()
        composeRule.onNodeWithText(tapToStart).assertExists()
        composeRule.onNodeWithText(recordAudioBtn.uppercase()).assertExists()

        composeRule.onNodeWithContentDescription(closeDesc).performClick()
        assertThat(dismissed).isTrue()
    }

    /**
     * T-317: the close icon must draw at its intended 20dp (not squeezed by the button's 14dp side
     * padding) and its touch target must be at least 48dp.
     */
    @Test
    fun closeButton_iconIsFullSizeAndTargetMeetsMinimum_andClickDismisses() {
        var dismissed = false

        composeRule.setContent {
            RecordAudioModal(
                contactName = "Abuela Rosa",
                isRecording = false,
                recordingDurationSeconds = 0,
                amplitudes = emptyList(),
                recordedFile = null,
                onStartRecording = {},
                onStopRecording = {},
                onCancelRecording = {},
                onSendAudio = {},
                onDismiss = { dismissed = true }
            )
        }

        val closeDesc = context.getString(R.string.close_action)

        composeRule.onNodeWithContentDescription(closeDesc).assertWidthIsAtLeast(20.dp)
        composeRule.onNodeWithContentDescription(closeDesc).assertHeightIsAtLeast(20.dp)

        composeRule
            .onNode(
                hasClickAction() and hasAnyDescendant(hasContentDescription(closeDesc)),
                useUnmergedTree = true
            )
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        assertThat(dismissed).isTrue()
    }

    @Test
    fun recordingState_rendersRecordingLabelAndTimeAndStopAction() {
        var stopped = false
        var cancelled = false

        composeRule.setContent {
            RecordAudioModal(
                contactName = "Abuela Rosa",
                isRecording = true,
                recordingDurationSeconds = 12,
                amplitudes = listOf(0.2f, 0.5f),
                recordedFile = null,
                onStartRecording = {},
                onStopRecording = { stopped = true },
                onCancelRecording = { cancelled = true },
                onSendAudio = {},
                onDismiss = {}
            )
        }

        val recordingLabel = context.getString(R.string.calma_wa_recording).uppercase()
        val stopBtn = context.getString(R.string.calma_wa_btn_stop).uppercase()
        val cancelBtn = context.getString(R.string.cancel).uppercase()

        composeRule.onNodeWithText(recordingLabel).assertExists()
        composeRule.onNodeWithText("00:12").assertExists()

        composeRule.onNodeWithText(stopBtn).performClick()
        assertThat(stopped).isTrue()

        composeRule.onNodeWithText(cancelBtn).performClick()
        assertThat(cancelled).isTrue()
    }

    @Test
    fun recordedState_rendersSendAndCancelActions() {
        var sent = false
        var cancelled = false
        val dir = File(context.cacheDir, "calma_wa_audios").apply { mkdirs() }
        val tempFile = File(dir, "audio_test.m4a").apply {
            writeText("dummy audio data")
            deleteOnExit()
        }

        composeRule.setContent {
            RecordAudioModal(
                contactName = "Abuela Rosa",
                isRecording = false,
                recordingDurationSeconds = 5,
                amplitudes = listOf(0.4f, 0.6f),
                recordedFile = tempFile,
                onStartRecording = {},
                onStopRecording = {},
                onCancelRecording = { cancelled = true },
                onSendAudio = { sent = true },
                onDismiss = {}
            )
        }

        val recordedLabel = context.getString(R.string.calma_wa_recorded).uppercase()
        val sendBtn = context.getString(R.string.calma_wa_btn_send).uppercase()
        val cancelBtn = context.getString(R.string.cancel).uppercase()

        composeRule.onNodeWithText(recordedLabel).assertExists()
        composeRule.onNodeWithText("00:05").assertExists()

        composeRule.onNodeWithText(sendBtn).performClick()
        assertThat(sent).isTrue()

        // S-11: a finished recording asks before it is thrown away.
        composeRule.onNodeWithText(cancelBtn).performClick()
        assertThat(cancelled).isFalse()
        composeRule.onNodeWithText(context.getString(R.string.calma_wa_discard_confirm)).performClick()
        assertThat(cancelled).isTrue()
    }

    /**
     * T-146 / PM-07: Permanent denial of microphone permission renders the standard
     * senior "ask your family" full-screen state with a single VOLVER button and no record button.
     */
    @Test
    fun micPermanentlyDenied_rendersAskFamilyStateAndVolverDismisses() {
        val app = ApplicationProvider.getApplicationContext<org.calmaphone.app.CalmaLauncherApp>()
        kotlinx.coroutines.runBlocking {
            app.container.featureStateManager.markPermissionRequested("perm_record_audio")
            app.container.featureStateManager.markPermissionPermanentlyDenied("perm_record_audio", true)
        }

        var dismissed = false
        composeRule.setContent {
            RecordAudioModal(
                contactName = "Abuela Rosa",
                isRecording = false,
                recordingDurationSeconds = 0,
                amplitudes = emptyList(),
                recordedFile = null,
                onStartRecording = {},
                onStopRecording = {},
                onCancelRecording = {},
                onSendAudio = {},
                onDismiss = { dismissed = true }
            )
        }

        val askFamily = context.getString(R.string.permission_missing_ask_family)
        val tapToStart = context.getString(R.string.record_audio_tap_to_start)
        val volverButton = context.getString(R.string.back_to_home)

        composeRule.onNodeWithText(askFamily).assertExists()
        composeRule.onNodeWithText(tapToStart).assertDoesNotExist()
        composeRule.onNodeWithText(volverButton, ignoreCase = true).assertExists().performClick()

        assertThat(dismissed).isTrue()

        // Clean up
        kotlinx.coroutines.runBlocking {
            app.container.featureStateManager.markPermissionRequested("perm_record_audio", false)
            app.container.featureStateManager.markPermissionPermanentlyDenied("perm_record_audio", false)
        }
    }

    /**
     * T-219: side by side, CANCELAR got the narrower half and broke mid-word ("CANCELA / R") at the
     * font size of the owner's Xiaomi. Stacked, it keeps one line, under the main action.
     */
    @Test
    @Config(qualifiers = "es-w360dp-h640dp-xhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun recordingControls_keepCancelOnOneLineBelowStop_atALargeFont() {
        composeRule.setContent {
            val system = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(system.density, 1.3f)) {
                RecordAudioModal(
                    contactName = "AA1 MIQUEL",
                    isRecording = true,
                    recordingDurationSeconds = 2,
                    amplitudes = emptyList(),
                    recordedFile = null,
                    onStartRecording = {},
                    onStopRecording = {},
                    onCancelRecording = {},
                    onSendAudio = {},
                    onDismiss = {}
                )
            }
        }

        val cancel = context.getString(R.string.cancel).uppercase()
        val stop = context.getString(R.string.calma_wa_btn_stop).uppercase()
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(cancel, useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        assertThat(layouts.single().lineCount).isEqualTo(1)

        val stopTop = composeRule.onNodeWithText(stop, useUnmergedTree = true).getUnclippedBoundsInRoot().top
        val cancelTop = composeRule.onNodeWithText(cancel, useUnmergedTree = true).getUnclippedBoundsInRoot().top
        assertThat(cancelTop).isGreaterThan(stopTop)
    }
}
