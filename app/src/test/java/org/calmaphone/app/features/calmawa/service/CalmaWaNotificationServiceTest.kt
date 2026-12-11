package org.calmaphone.app.features.calmawa.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalmaWaNotificationServiceTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        CalmaWaNotificationService.clearAllCounts()
    }

    @Test
    fun isCallNotification_matchesKnownChannelId() {
        val sbn = mockk<StatusBarNotification>()
        val notification = Notification.Builder(context, "call_notification").build()

        every { sbn.notification } returns notification

        assertThat(CalmaWaNotificationService.isCallNotification(sbn)).isTrue()
    }

    @Test
    fun isCallNotification_matchesVoipNotificationChannelId() {
        val sbn = mockk<StatusBarNotification>()
        val notification = Notification.Builder(context, "voip_notification").build()

        every { sbn.notification } returns notification

        assertThat(CalmaWaNotificationService.isCallNotification(sbn)).isTrue()
    }

    @Test
    fun isCallNotification_matchesCategoryCall() {
        val sbn = mockk<StatusBarNotification>()
        val notification = Notification.Builder(context, "generic_channel")
            .setCategory(Notification.CATEGORY_CALL)
            .build()

        every { sbn.notification } returns notification

        assertThat(CalmaWaNotificationService.isCallNotification(sbn)).isTrue()
    }

    @Test
    fun isCallNotification_returnsFalseForStandardMessage() {
        val sbn = mockk<StatusBarNotification>()
        val notification = Notification.Builder(context, "messages_channel")
            .setCategory(Notification.CATEGORY_MESSAGE)
            .build()

        every { sbn.notification } returns notification

        assertThat(CalmaWaNotificationService.isCallNotification(sbn)).isFalse()
    }

    @Test
    fun extractHangupPendingIntent_returnsLastAction() {
        val intent1 = PendingIntent.getActivity(context, 1, Intent("ACTION_MUTE"), PendingIntent.FLAG_IMMUTABLE)
        val intent2 = PendingIntent.getActivity(context, 2, Intent("ACTION_HANGUP"), PendingIntent.FLAG_IMMUTABLE)

        @Suppress("DEPRECATION")
        val action1 = Notification.Action.Builder(0, "Mute", intent1).build()
        @Suppress("DEPRECATION")
        val action2 = Notification.Action.Builder(0, "Hang up", intent2).build()

        val notification = Notification.Builder(context, "test_channel")
            .setContentTitle("Call")
            .addAction(action1)
            .addAction(action2)
            .build()

        val result = CalmaWaNotificationService.extractHangupPendingIntent(notification)
        assertThat(result).isEqualTo(intent2)
    }

    @Test
    fun unreadCounts_updateAndClear() {
        CalmaWaNotificationService.updateCount("Alice", 3)
        CalmaWaNotificationService.updateCount("Bob", 1)

        assertThat(CalmaWaNotificationService.unreadCounts.value["Alice"]).isEqualTo(3)
        assertThat(CalmaWaNotificationService.unreadCounts.value["Bob"]).isEqualTo(1)

        CalmaWaNotificationService.clearCount("Alice")
        assertThat(CalmaWaNotificationService.unreadCounts.value["Alice"]).isNull()
        assertThat(CalmaWaNotificationService.unreadCounts.value["Bob"]).isEqualTo(1)
    }

    @Test
    fun isCallNotification_matchesCallStyleExtras() {
        val sbn = mockk<StatusBarNotification>()
        val notification = Notification.Builder(context, "generic_channel")
            .setExtras(android.os.Bundle().apply {
                putString(Notification.EXTRA_TEMPLATE, "android.app.Notification\$CallStyle")
            })
            .build()

        every { sbn.notification } returns notification
        assertThat(CalmaWaNotificationService.isCallNotification(sbn)).isTrue()
    }

    @Test
    fun isCallNotification_matchesMultilingualActionKeywords() {
        val testKeywords = listOf(
            "Raccrocher", // French
            "Auflegen",    // German
            "Riaggancia",  // Italian
            "Desligar",    // Portuguese
            "Ophangen",    // Dutch
            "काटें",        // Hindi
            "挂断"          // Chinese
        )

        val intent = PendingIntent.getActivity(context, 10, Intent("ACTION_TEST"), PendingIntent.FLAG_IMMUTABLE)

        for (keyword in testKeywords) {
            val sbn = mockk<StatusBarNotification>()
            @Suppress("DEPRECATION")
            val action = Notification.Action.Builder(0, keyword, intent).build()
            val notification = Notification.Builder(context, "custom_channel")
                .addAction(action)
                .setOngoing(true)
                .build()

            every { sbn.notification } returns notification
            assertThat(CalmaWaNotificationService.isCallNotification(sbn)).isTrue()
        }
    }

    /**
     * N-06: the keyword sets are short common verbs and used to be matched with `contains`, so
     * "Send" (contains "end"), "Responder" (contains "end") and "finish" (contains "fin") turned
     * an ordinary chat notification into a CALL -- whose action was then cached as the hangup
     * PendingIntent that the auto-hangup daemon fires unattended.
     */
    @Test
    fun isCallNotification_ignoresMessageActionsThatMerelyContainAKeyword() {
        val intent = PendingIntent.getActivity(context, 11, Intent("ACTION_SEND"), PendingIntent.FLAG_IMMUTABLE)

        for (actionTitle in listOf("Send", "Responder", "Finish reading", "Enviar")) {
            val sbn = mockk<StatusBarNotification>()
            @Suppress("DEPRECATION")
            val action = Notification.Action.Builder(0, actionTitle, intent).build()
            val notification = Notification.Builder(context, "custom_channel")
                .addAction(action)
                .setContentTitle("Ana")
                .build()

            every { sbn.notification } returns notification
            assertThat(CalmaWaNotificationService.isCallNotification(sbn)).isFalse()
        }
    }

    @Test
    fun extractHangupPendingIntent_doesNotMistakeSendForHangUp() {
        val sendIntent = PendingIntent.getActivity(context, 12, Intent("ACTION_SEND"), PendingIntent.FLAG_IMMUTABLE)
        @Suppress("DEPRECATION")
        val send = Notification.Action.Builder(0, "Send", sendIntent).build()
        val notification = Notification.Builder(context, "custom_channel").addAction(send).build()

        assertThat(CalmaWaNotificationService.extractHangupPendingIntent(notification)).isNull()
    }

    @Test
    fun extractHangupPendingIntent_prioritizesCallStyleHangUpIntent() {
        val callStyleIntent = PendingIntent.getActivity(context, 100, Intent("ACTION_CALL_STYLE_HANGUP"), PendingIntent.FLAG_IMMUTABLE)
        val actionIntent = PendingIntent.getActivity(context, 101, Intent("ACTION_FALLBACK"), PendingIntent.FLAG_IMMUTABLE)

        @Suppress("DEPRECATION")
        val action = Notification.Action.Builder(0, "Hang up", actionIntent).build()
        val notification = Notification.Builder(context, "test_channel")
            .addAction(action)
            .setExtras(android.os.Bundle().apply {
                putParcelable(Notification.EXTRA_HANG_UP_INTENT, callStyleIntent)
            })
            .build()

        val result = CalmaWaNotificationService.extractHangupPendingIntent(notification)
        assertThat(result).isEqualTo(callStyleIntent)
    }

    @Test
    fun extractHangupPendingIntent_prioritizesSemanticActionDelete() {
        val deleteIntent = PendingIntent.getActivity(context, 200, Intent("ACTION_DELETE"), PendingIntent.FLAG_IMMUTABLE)
        val regularIntent = PendingIntent.getActivity(context, 201, Intent("ACTION_REGULAR"), PendingIntent.FLAG_IMMUTABLE)

        @Suppress("DEPRECATION")
        val actionDelete = Notification.Action.Builder(0, "SomeAction", deleteIntent)
            .setSemanticAction(Notification.Action.SEMANTIC_ACTION_DELETE)
            .build()
        @Suppress("DEPRECATION")
        val actionRegular = Notification.Action.Builder(0, "AnotherAction", regularIntent).build()

        val notification = Notification.Builder(context, "test_channel")
            .addAction(actionRegular)
            .addAction(actionDelete)
            .build()

        val result = CalmaWaNotificationService.extractHangupPendingIntent(notification)
        assertThat(result).isEqualTo(deleteIntent)
    }

    @Test
    fun extractHangupPendingIntent_matchesMultilingualActionTitles() {
        val languagesToTest = mapOf(
            "French" to "Raccrocher",
            "German" to "Auflegen",
            "Italian" to "Riaggancia",
            "Portuguese" to "Desligar",
            "Dutch" to "Ophangen",
            "Hindi" to "काटें",
            "Chinese" to "挂断",
            "Russian" to "Сбросить",
            "Japanese" to "拒否"
        )

        for ((lang, keyword) in languagesToTest) {
            val hangupIntent = PendingIntent.getActivity(context, lang.hashCode(), Intent("ACTION_$lang"), PendingIntent.FLAG_IMMUTABLE)
            val muteIntent = PendingIntent.getActivity(context, lang.hashCode() + 1, Intent("ACTION_MUTE_$lang"), PendingIntent.FLAG_IMMUTABLE)

            @Suppress("DEPRECATION")
            val muteAction = Notification.Action.Builder(0, "Mute", muteIntent).build()
            @Suppress("DEPRECATION")
            val hangupAction = Notification.Action.Builder(0, keyword, hangupIntent).build()

            val notification = Notification.Builder(context, "channel_$lang")
                .addAction(muteAction)
                .addAction(hangupAction)
                .build()

            val result = CalmaWaNotificationService.extractHangupPendingIntent(notification)
            assertThat(result).isEqualTo(hangupIntent)
        }
    }

    @Test
    fun extractHangupPendingIntent_skipsReplyAndMuteSemanticActions() {
        val replyIntent = PendingIntent.getActivity(context, 301, Intent("ACTION_REPLY"), PendingIntent.FLAG_IMMUTABLE)
        val hangupIntent = PendingIntent.getActivity(context, 302, Intent("ACTION_HANGUP"), PendingIntent.FLAG_IMMUTABLE)

        // Action title contains "end" but semantic action is REPLY
        @Suppress("DEPRECATION")
        val replyAction = Notification.Action.Builder(0, "Send message", replyIntent)
            .setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY)
            .build()

        @Suppress("DEPRECATION")
        val hangupAction = Notification.Action.Builder(0, "Hang up", hangupIntent).build()

        val notification = Notification.Builder(context, "test_channel")
            .addAction(replyAction)
            .addAction(hangupAction)
            .build()

        val result = CalmaWaNotificationService.extractHangupPendingIntent(notification)
        assertThat(result).isEqualTo(hangupIntent)
    }

    // B-01: a ringing WhatsApp call must never arm the auto-hangup daemon.

    @Test
    fun isRingingIncomingCall_trueWithCallStyleAnswerOrDeclineOnly() {
        val pi = PendingIntent.getActivity(context, 200, Intent("X"), PendingIntent.FLAG_IMMUTABLE)
        val withAnswer = Notification.Builder(context, "test_channel")
            .setExtras(android.os.Bundle().apply { putParcelable("android.answerIntent", pi) })
            .build()
        val withDeclineOnly = Notification.Builder(context, "test_channel")
            .setExtras(android.os.Bundle().apply { putParcelable(Notification.EXTRA_DECLINE_INTENT, pi) })
            .build()
        assertThat(CalmaWaNotificationService.isRingingIncomingCall(withAnswer)).isTrue()
        assertThat(CalmaWaNotificationService.isRingingIncomingCall(withDeclineOnly)).isTrue()
    }

    @Test
    fun isRingingIncomingCall_trueWithAnAnswerAction() {
        val pi = PendingIntent.getActivity(context, 201, Intent("X"), PendingIntent.FLAG_IMMUTABLE)
        @Suppress("DEPRECATION")
        val notification = Notification.Builder(context, "test_channel")
            .addAction(Notification.Action.Builder(0, "Rechazar", pi).build())
            .addAction(Notification.Action.Builder(0, "Contestar", pi).build())
            .build()
        assertThat(CalmaWaNotificationService.isRingingIncomingCall(notification)).isTrue()
    }

    @Test
    fun isRingingIncomingCall_falseForAnOngoingCall() {
        val pi = PendingIntent.getActivity(context, 202, Intent("X"), PendingIntent.FLAG_IMMUTABLE)
        @Suppress("DEPRECATION")
        val notification = Notification.Builder(context, "test_channel")
            .setOngoing(true)
            .addAction(Notification.Action.Builder(0, "Colgar", pi).build())
            .setExtras(android.os.Bundle().apply { putParcelable(Notification.EXTRA_HANG_UP_INTENT, pi) })
            .build()
        assertThat(CalmaWaNotificationService.isRingingIncomingCall(notification)).isFalse()
    }

    @Test
    fun extractHangupPendingIntent_neverReturnsTheDeclineIntent() {
        val decline = PendingIntent.getActivity(context, 203, Intent("DECLINE"), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(context, "test_channel")
            .setExtras(android.os.Bundle().apply { putParcelable(Notification.EXTRA_DECLINE_INTENT, decline) })
            .build()
        assertThat(CalmaWaNotificationService.extractHangupPendingIntent(notification)).isNotEqualTo(decline)
    }

    @Test
    fun callWaiting_ongoingCallSurvivesSimultaneousRingingNotification() {
        val service = CalmaWaNotificationService()
        CalmaWaNotificationService.clearActiveCallState("test setup")

        val ongoingHangupIntent = PendingIntent.getActivity(context, 501, Intent("ACTION_HANGUP_ONGOING"), PendingIntent.FLAG_IMMUTABLE)
        val ringingHangupIntent = PendingIntent.getActivity(context, 502, Intent("ACTION_DECLINE_RINGING"), PendingIntent.FLAG_IMMUTABLE)

        // 1. Ongoing call notification posted
        val ongoingSbn = mockk<StatusBarNotification>()
        every { ongoingSbn.packageName } returns CalmaWaNotificationService.PACKAGE_WHATSAPP
        every { ongoingSbn.key } returns "0|com.whatsapp|100|null|10001"
        @Suppress("DEPRECATION")
        val ongoingNotif = Notification.Builder(context, "call_channel")
            .setOngoing(true)
            .addAction(Notification.Action.Builder(0, "End", ongoingHangupIntent).build())
            .setExtras(android.os.Bundle().apply {
                putParcelable(Notification.EXTRA_HANG_UP_INTENT, ongoingHangupIntent)
            })
            .build()
        every { ongoingSbn.notification } returns ongoingNotif

        service.handleCallNotificationPosted(ongoingSbn)

        assertThat(CalmaWaNotificationService.hasActiveCall.value).isTrue()
        assertThat(CalmaWaNotificationService.activeCallPendingIntent.value).isEqualTo(ongoingHangupIntent)

        // 2. Second incoming call ringing notification posted (call waiting)
        val ringingSbn = mockk<StatusBarNotification>()
        every { ringingSbn.packageName } returns CalmaWaNotificationService.PACKAGE_WHATSAPP
        every { ringingSbn.key } returns "0|com.whatsapp|101|null|10002"
        val ringingNotif = Notification.Builder(context, "call_channel")
            .setExtras(android.os.Bundle().apply {
                putParcelable(Notification.EXTRA_DECLINE_INTENT, ringingHangupIntent)
            })
            .build()
        every { ringingSbn.notification } returns ringingNotif

        service.handleCallNotificationPosted(ringingSbn)

        // Crucial invariant: The ongoing call's hangup intent must NOT be clobbered by the ringing notification!
        assertThat(CalmaWaNotificationService.hasActiveCall.value).isTrue()
        assertThat(CalmaWaNotificationService.activeCallPendingIntent.value).isEqualTo(ongoingHangupIntent)

        // 3. Ringing notification removed (e.g. caller hung up before answer)
        service.handleCallNotificationRemoved(ringingSbn)

        // Ongoing call is still intact
        assertThat(CalmaWaNotificationService.hasActiveCall.value).isTrue()
        assertThat(CalmaWaNotificationService.activeCallPendingIntent.value).isEqualTo(ongoingHangupIntent)

        // 4. Finally ongoing call is removed
        service.handleCallNotificationRemoved(ongoingSbn)
        assertThat(CalmaWaNotificationService.hasActiveCall.value).isFalse()
        assertThat(CalmaWaNotificationService.activeCallPendingIntent.value).isNull()
    }

    @Test
    fun keywordFallback_incrementsCounterAndInvokesHook() {
        CalmaWaNotificationService.resetKeywordFallbackCountForTesting()
        assertThat(CalmaWaNotificationService.keywordFallbackCount).isEqualTo(0)

        var hookReason: String? = null
        CalmaWaNotificationService.onKeywordFallbackUsed = { reason ->
            hookReason = reason
        }

        // Test fallback in isRingingIncomingCall (action title keyword, no CallStyle / semantic action)
        val dummyIntent = PendingIntent.getActivity(context, 601, Intent("ACTION_DUMMY"), PendingIntent.FLAG_IMMUTABLE)
        @Suppress("DEPRECATION")
        val ringingWithKeywordOnly = Notification.Builder(context, "generic_channel")
            .addAction(Notification.Action.Builder(0, "Contestar", dummyIntent).build())
            .build()

        val isRinging = CalmaWaNotificationService.isRingingIncomingCall(ringingWithKeywordOnly)
        assertThat(isRinging).isTrue()
        assertThat(CalmaWaNotificationService.keywordFallbackCount).isEqualTo(1)
        assertThat(hookReason).contains("isRingingIncomingCall")

        // Test fallback in extractHangupPendingIntent (action title keyword, no CallStyle / semantic delete)
        @Suppress("DEPRECATION")
        val callWithHangupKeyword = Notification.Builder(context, "generic_channel")
            .addAction(Notification.Action.Builder(0, "Raccrocher", dummyIntent).build())
            .build()

        val extracted = CalmaWaNotificationService.extractHangupPendingIntent(callWithHangupKeyword)
        assertThat(extracted).isEqualTo(dummyIntent)
        assertThat(CalmaWaNotificationService.keywordFallbackCount).isEqualTo(2)
        assertThat(hookReason).contains("extractHangupPendingIntent")
    }
}
