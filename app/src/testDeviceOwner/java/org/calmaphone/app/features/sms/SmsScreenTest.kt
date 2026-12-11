package org.calmaphone.app.features.sms

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import org.calmaphone.app.core.data.model.SimpleSms
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SmsScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun emptyInbox_rendersTitleAndNoMessages() {
        composeRule.setContent {
            SmsScreen(
                onNavigateBack = {},
                smsLoader = { emptyList() },
                simReadyChecker = { true }
            )
        }

        val title = context.getString(R.string.home_tile_messages)
        val noMessages = context.getString(R.string.no_messages)

        composeRule.onNodeWithText(title).assertExists()
        // S-14: shown once loading has finished, no longer under the spinner.
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(noMessages).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(noMessages).assertExists()
    }

    @Test
    fun simNotReady_rendersNoSignalWarning() {
        composeRule.setContent {
            SmsScreen(
                onNavigateBack = {},
                smsLoader = { emptyList() },
                simReadyChecker = { false }
            )
        }

        val noSim = context.getString(R.string.home_alert_no_sim_title)
        composeRule.onNodeWithText(noSim).assertExists()
    }

    @Test
    fun inboxWithMessages_rendersSenderAndBody() {
        val messages = listOf(
            SimpleSms(
                id = "1",
                address = "+34612345678",
                senderName = "Grandson Leo",
                body = "Hello grandpa! How are you?",
                date = System.currentTimeMillis() - 60000L,
                isRead = true,
                isSentByMe = false
            )
        )

        composeRule.setContent {
            SmsScreen(
                onNavigateBack = {},
                smsLoader = { messages },
                simReadyChecker = { true }
            )
        }

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Grandson Leo").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Grandson Leo").assertExists()
        composeRule.onNodeWithText("Hello grandpa! How are you?").assertExists()
    }


    private fun detailMessage() = SimpleSms(
        id = "2",
        address = "+34699887766",
        senderName = "Daughter Maria",
        body = "Remember your appointment tomorrow at 10.",
        date = System.currentTimeMillis() - 120000L,
        isRead = true,
        isSentByMe = false
    )

    /**
     * The detail view has one way out, the shared VOLVER bar, which dispatches Back. It used to
     * add two CLOSE buttons and a CALL button on top of it: three exits and a call the senior
     * could place by accident while reading.
     *
     * T-302: the open message is detected by its sender header, not by the listen button, which
     * only exists when text-to-speech is on.
     */
    @Test
    fun clickingMessage_opensDetailWithoutExtraExits_andBackReturnsToInbox() {
        val messages = listOf(detailMessage())
        val openedHeader = context.getString(R.string.from_sender, "Daughter Maria")
        var backDispatcher: androidx.activity.OnBackPressedDispatcher? = null

        composeRule.setContent {
            backDispatcher = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current
                ?.onBackPressedDispatcher
            SmsScreen(
                onNavigateBack = {},
                smsLoader = { messages },
                simReadyChecker = { true }
            )
        }

        // The inbox loads on Dispatchers.IO (SmsScreen's LaunchedEffect), so the row is not on
        // screen on the first frame; wait for it rather than racing the loader.
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Daughter Maria").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(openedHeader).assertDoesNotExist()

        // Tap the message card to open detail
        composeRule.onNodeWithText("Daughter Maria").performClick()

        composeRule.onNodeWithText(openedHeader).assertExists()
        composeRule.onNodeWithText(messages[0].body).assertExists()
        composeRule.onAllNodesWithText(context.getString(R.string.close_action), ignoreCase = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithText(context.getString(R.string.call_contact), substring = true, ignoreCase = true)
            .assertCountEquals(0)

        // VOLVER dispatches Back: the message closes, the inbox is back.
        composeRule.runOnIdle { backDispatcher!!.onBackPressed() }
        composeRule.onNodeWithText(openedHeader).assertDoesNotExist()
        composeRule.onNodeWithText("Daughter Maria").assertExists()
    }

    private fun openDetail(ttsEnabled: Boolean) {
        val messages = listOf(detailMessage())
        composeRule.setContent {
            SmsScreen(
                onNavigateBack = {},
                smsLoader = { messages },
                simReadyChecker = { true },
                ttsEnabled = ttsEnabled
            )
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Daughter Maria").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Daughter Maria").performClick()
        composeRule.onNodeWithText(messages[0].body).assertExists()
    }

    @Test
    fun ttsDisabled_hidesTheListenButton() {
        openDetail(ttsEnabled = false)

        composeRule.onAllNodesWithText(context.getString(R.string.listen_message), ignoreCase = true)
            .assertCountEquals(0)
    }

    @Test
    fun ttsEnabled_showsTheListenButton() {
        openDetail(ttsEnabled = true)

        composeRule.onNodeWithText(context.getString(R.string.listen_message), ignoreCase = true).assertExists()
    }

    /** T-302: the parameter defaults to the build flag, which ships off. */
    @Test
    fun defaultFollowsTheBuildFlag() {
        assertThat(org.calmaphone.app.core.policy.Distribution.TTS_ENABLED).isFalse()
    }
}
