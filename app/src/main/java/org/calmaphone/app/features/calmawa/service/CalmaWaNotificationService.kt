package org.calmaphone.app.features.calmawa.service

import android.app.Notification
import android.app.PendingIntent
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationCompat
import org.calmaphone.app.core.di.AppContainerProvider
import org.calmaphone.app.core.policy.NotificationFilterPolicy
import org.calmaphone.app.core.settings.SettingsCatalog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Unified notification listener service that handles both:
 * 1. WhatsApp unread messages counting in real time.
 * 2. WhatsApp active call detection and hangup PendingIntent extraction.
 */
open class CalmaWaNotificationService : org.calmaphone.app.core.notifications.GlobalNotificationListenerService() {

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance == this) {
            instance = null
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        syncInitialNotifications()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        if (instance == this) {
            instance = null
        }
        // C-27: a disconnect is precisely the moment these flags stop being trustworthy -- we will
        // no longer be told when the call notification is removed. Leaving hasActiveCall latched
        // true made the auto-hangup daemon arm on every resume and blindly end whatever call
        // Telecom had, including an incoming cellular one.
        clearActiveCallState("listener disconnected")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        // N-09: the filter runs first, and on every package -- the whole point is the ones this
        // service otherwise ignores.
        if (applyNotificationFilter(sbn)) return

        if (sbn.packageName !in WHATSAPP_PACKAGES) return

        // WA-02 / T-182: stop listener processing when calma_wa_enabled is false
        if (!isCalmaWaEnabled()) return

        if (isCallNotification(sbn)) {
            handleCallNotificationPosted(sbn)
        } else {
            handleMessageNotificationPosted(sbn)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName !in WHATSAPP_PACKAGES) return

        // WA-02 / T-182: stop listener processing when calma_wa_enabled is false
        if (!isCalmaWaEnabled()) return

        if (isCallNotification(sbn)) {
            handleCallNotificationRemoved(sbn)
        } else {
            handleMessageNotificationRemoved(sbn)
        }
    }

    private val notificationKeyToSender = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun handleMessageNotificationPosted(sbn: StatusBarNotification) {
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(sbn.notification)

        val sender = if (style != null) {
            style.conversationTitle?.toString()
                ?: style.messages.lastOrNull()?.person?.name?.toString()
        } else {
            sbn.notification.extras?.getString(Notification.EXTRA_TITLE)
        } ?: return

        notificationKeyToSender[sbn.key] = sender
        val count = if (style != null) maxOf(1, style.messages.size) else 1
        updateCount(sender, count)
    }

    private fun handleMessageNotificationRemoved(sbn: StatusBarNotification) {
        val registeredSender = notificationKeyToSender.remove(sbn.key)
        if (registeredSender != null) {
            clearCount(registeredSender)
        }
        val title = sbn.notification.extras?.getString(Notification.EXTRA_TITLE)
        if (title != null) {
            clearCount(title)
        }
        try {
            val active = activeNotifications
            val hasActiveWhatsApp = active?.any {
                it.packageName in WHATSAPP_PACKAGES && !isCallNotification(it)
            } == true
            if (!hasActiveWhatsApp) {
                clearAllCounts()
            }
        } catch (e: Exception) {
            Log.d(TAG, "Failed to inspect active notifications (possibly in test environment)", e)
        }
    }

    internal fun handleCallNotificationPosted(sbn: StatusBarNotification) {
        val notifKey = "${sbn.packageName}:${sbn.key}"
        // B-01: a call that is still ringing is not "in progress". Treating it as one armed the
        // auto-hangup daemon, which fired the notification's decline intent two seconds later and
        // rejected an incoming WhatsApp call while the senior was looking at Home. When the call
        // is answered WhatsApp reposts the notification as an ongoing call and it lands below.
        if (isRingingIncomingCall(sbn.notification)) {
            // T-112: In a call-waiting scenario (ongoing call + second incoming ringing),
            // remove only THIS notification's key from the active calls map, never clobbering
            // any other ongoing call that is already active.
            activeCallIntentsByNotificationKey.remove(notifKey)
            _activeCallPendingIntent.value = activeCallIntentsByNotificationKey.values.lastOrNull()
            _hasActiveCall.value = activeCallIntentsByNotificationKey.isNotEmpty()
            Log.i(TAG, "Incoming WhatsApp call ringing ($notifKey); not treated as an active call.")
            return
        }
        val hangupIntent = extractHangupPendingIntent(sbn.notification)
        if (hangupIntent != null) {
            activeCallIntentsByNotificationKey[notifKey] = hangupIntent
            _activeCallPendingIntent.value = hangupIntent
            _hasActiveCall.value = true
            Log.i(TAG, "Active WhatsApp call detected ($notifKey). Hangup PendingIntent cached.")
        }
    }

    internal fun handleCallNotificationRemoved(sbn: StatusBarNotification) {
        val notifKey = "${sbn.packageName}:${sbn.key}"
        activeCallIntentsByNotificationKey.remove(notifKey)
        _activeCallPendingIntent.value = activeCallIntentsByNotificationKey.values.lastOrNull()
        _hasActiveCall.value = activeCallIntentsByNotificationKey.isNotEmpty()
        Log.i(TAG, "WhatsApp call notification removed ($notifKey).")
    }

    protected open fun isCalmaWaEnabled(): Boolean {
        isCalmaWaEnabledOverride?.let { return it }
        val store = (applicationContext as? AppContainerProvider)?.container?.settingsStore
        return store?.now(SettingsCatalog.CALMA_WA_ENABLED) ?: true
    }

    private fun syncInitialNotifications() {
        if (!isCalmaWaEnabled()) {
            clearActiveCallState("Calma WA disabled")
            _unreadCounts.value = emptyMap()
            return
        }
        try {
            val active = activeNotifications ?: return
            var sawWhatsAppNotification = false
            for (sbn in active) {
                if (sbn.packageName in WHATSAPP_PACKAGES) {
                    sawWhatsAppNotification = true
                    onNotificationPosted(sbn)
                }
            }
            // C-27 self-heal: reconnecting with no WhatsApp notification at all means any call we
            // believed was in progress ended while we were not listening. Without this, a removal
            // missed during a disconnect latched the flag true for the rest of the process.
            if (!sawWhatsAppNotification) {
                clearActiveCallState("no WhatsApp notification present on reconnect")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error syncing initial notifications", e)
        }
    }

    fun attemptHangUpFromActiveNotifications(): Boolean {
        for ((key, intent) in activeCallIntentsByNotificationKey) {
            try {
                intent.send()
                activeCallIntentsByNotificationKey.remove(key)
                _activeCallPendingIntent.value = activeCallIntentsByNotificationKey.values.lastOrNull()
                _hasActiveCall.value = activeCallIntentsByNotificationKey.isNotEmpty()
                Log.i(TAG, "Successfully triggered cached hangup PendingIntent for $key")
                return true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to send cached hangup PendingIntent for $key", e)
                activeCallIntentsByNotificationKey.remove(key)
                _activeCallPendingIntent.value = activeCallIntentsByNotificationKey.values.lastOrNull()
                _hasActiveCall.value = activeCallIntentsByNotificationKey.isNotEmpty()
            }
        }

        // Fallback: scan all active notifications from WhatsApp
        try {
            val active = activeNotifications ?: return false
            for (sbn in active) {
                if (sbn.packageName in WHATSAPP_PACKAGES && isCallNotification(sbn) && !isRingingIncomingCall(sbn.notification)) {
                    val intent = extractHangupPendingIntent(sbn.notification)
                    if (intent != null) {
                        return try {
                            intent.send()
                            val key = "${sbn.packageName}:${sbn.key}"
                            activeCallIntentsByNotificationKey.remove(key)
                            _activeCallPendingIntent.value = activeCallIntentsByNotificationKey.values.lastOrNull()
                            _hasActiveCall.value = activeCallIntentsByNotificationKey.isNotEmpty()
                            Log.i(TAG, "Found call in active notifications and executed hangup intent")
                            true
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to send scanned hangup PendingIntent", e)
                            false
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error scanning active notifications for hangup", e)
        }

        return false
    }

    companion object {
        private const val TAG = "CalmaWaNotifService"
        const val PACKAGE_WHATSAPP = "com.whatsapp"
        const val PACKAGE_WHATSAPP_BUSINESS = "com.whatsapp.w4b"
        // T-305: one list for the service and for the notification filter's WhatsApp exemption.
        val WHATSAPP_PACKAGES: Set<String> = NotificationFilterPolicy.WHATSAPP_PACKAGES

        val CALL_CHANNEL_IDS = setOf(
            "call_notification",
            "voip_notification",
            "voip_voice_chat_notification",
            "voip_call_ghost_notification",
            "call",
            "calls",
            "voip"
        )

        @Volatile
        var instance: CalmaWaNotificationService? = null
            private set

        internal val activeCallIntentsByNotificationKey = java.util.concurrent.ConcurrentHashMap<String, PendingIntent>()

        private val _keywordFallbackCount = java.util.concurrent.atomic.AtomicInteger(0)
        val keywordFallbackCount: Int get() = _keywordFallbackCount.get()

        var onKeywordFallbackUsed: ((reason: String) -> Unit)? = null

        fun recordKeywordFallback(reason: String) {
            val count = _keywordFallbackCount.incrementAndGet()
            Log.w(TAG, "Call classification decided by keyword fallback ($reason). Total fallback count: $count")
            onKeywordFallbackUsed?.invoke(reason)
        }

        @androidx.annotation.VisibleForTesting
        var isCalmaWaEnabledOverride: Boolean? = null

        @androidx.annotation.VisibleForTesting
        fun resetKeywordFallbackCountForTesting() {
            _keywordFallbackCount.set(0)
            onKeywordFallbackUsed = null
            isCalmaWaEnabledOverride = null
        }

        private val _unreadCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
        val unreadCounts: StateFlow<Map<String, Int>> = _unreadCounts.asStateFlow()

        private val _activeCallPendingIntent = MutableStateFlow<PendingIntent?>(null)
        val activeCallPendingIntent: StateFlow<PendingIntent?> = _activeCallPendingIntent.asStateFlow()

        /**
         * Drops the belief that a WhatsApp call is in progress. Call this whenever that belief
         * stops being trustworthy: the call was hung up, the listener disconnected, or it
         * reconnected and found no WhatsApp notification (C-27).
         */
        fun clearActiveCallState(reason: String) {
            if (_hasActiveCall.value || _activeCallPendingIntent.value != null || activeCallIntentsByNotificationKey.isNotEmpty()) {
                Log.i(TAG, "Clearing WhatsApp active-call state: $reason")
            }
            activeCallIntentsByNotificationKey.clear()
            _activeCallPendingIntent.value = null
            _hasActiveCall.value = false
        }

        private val _hasActiveCall = MutableStateFlow(false)
        val hasActiveCall: StateFlow<Boolean> = _hasActiveCall.asStateFlow()

        @androidx.annotation.VisibleForTesting
        fun hasActiveCallOverrideForTesting(active: Boolean) {
            _hasActiveCall.value = active
        }

        fun updateCount(sender: String, count: Int) {
            if (sender.isBlank()) return
            _unreadCounts.update { current ->
                val next = current.toMutableMap()
                next[sender] = count
                next
            }
        }

        fun clearCount(sender: String) {
            if (sender.isBlank()) return
            _unreadCounts.update { current ->
                val next = current.toMutableMap()
                next.remove(sender)
                next
            }
        }

        fun clearAllCounts() {
            _unreadCounts.value = emptyMap()
        }

        /**
         * Multilingual keywords for identifying call actions (hangup/decline)
         * and call titles across different system languages.
         *
         * To add a new language in the future:
         * Simply append a new [LanguageCallKeywords] entry to [SUPPORTED_CALL_LANGUAGES].
         */
        data class LanguageCallKeywords(
            val languageCode: String,
            val languageName: String,
            val hangupKeywords: Set<String>,
            val callTitleKeywords: Set<String>
        )

        /**
         * Extensible table of supported languages for call detection.
         * Includes requested languages (French, German, Italian, Portuguese, Dutch, Hindi, Chinese)
         * along with the most globally spoken languages (Spanish, English, Russian, Arabic, Japanese, Korean, Turkish, Polish, Bengali, Indonesian).
         */
        val SUPPORTED_CALL_LANGUAGES: List<LanguageCallKeywords> = listOf(
            // 1. English
            LanguageCallKeywords(
                languageCode = "en",
                languageName = "English",
                hangupKeywords = setOf("hang", "decline", "reject", "end", "cancel", "dismiss"),
                callTitleKeywords = setOf("call", "incoming call", "ongoing call")
            ),
            // 2. Spanish
            LanguageCallKeywords(
                languageCode = "es",
                languageName = "Spanish",
                hangupKeywords = setOf("colgar", "rechazar", "finalizar", "terminar", "cancelar"),
                callTitleKeywords = setOf("llamada")
            ),
            // 3. French
            LanguageCallKeywords(
                languageCode = "fr",
                languageName = "French",
                hangupKeywords = setOf("raccrocher", "refuser", "rejeter", "terminer", "fin", "annuler"),
                callTitleKeywords = setOf("appel")
            ),
            // 4. German
            LanguageCallKeywords(
                languageCode = "de",
                languageName = "German",
                hangupKeywords = setOf("auflegen", "ablehnen", "beenden", "abbrechen"),
                callTitleKeywords = setOf("anruf")
            ),
            // 5. Italian
            LanguageCallKeywords(
                languageCode = "it",
                languageName = "Italian",
                hangupKeywords = setOf("riaggancia", "rifiuta", "termina", "chiudi", "fine", "annulla"),
                callTitleKeywords = setOf("chiamata")
            ),
            // 6. Portuguese
            LanguageCallKeywords(
                languageCode = "pt",
                languageName = "Portuguese",
                hangupKeywords = setOf("desligar", "recusar", "rejeitar", "encerrar", "terminar", "cancelar"),
                callTitleKeywords = setOf("chamada")
            ),
            // 7. Dutch
            LanguageCallKeywords(
                languageCode = "nl",
                languageName = "Dutch",
                hangupKeywords = setOf("ophangen", "weigeren", "beëindigen", "beindigen", "afwijzen", "annuleren"),
                callTitleKeywords = setOf("oproep", "bellen")
            ),
            // 8. Hindi
            LanguageCallKeywords(
                languageCode = "hi",
                languageName = "Hindi",
                hangupKeywords = setOf("काटें", "अस्वीकार", "रद्द", "समाप्त"),
                callTitleKeywords = setOf("कॉल")
            ),
            // 9. Chinese (Simplified & Traditional)
            LanguageCallKeywords(
                languageCode = "zh",
                languageName = "Chinese",
                hangupKeywords = setOf("挂断", "掛斷", "拒绝", "結束", "结束", "取消"),
                callTitleKeywords = setOf("通话", "通話", "来电", "來電", "电话", "電話")
            ),
            // 10. Russian
            LanguageCallKeywords(
                languageCode = "ru",
                languageName = "Russian",
                hangupKeywords = setOf("сбросить", "отклонить", "завершить", "отбой", "отмена"),
                callTitleKeywords = setOf("звонок", "вызов")
            ),
            // 11. Arabic
            LanguageCallKeywords(
                languageCode = "ar",
                languageName = "Arabic",
                hangupKeywords = setOf("رفض", "إنهاء", "إلغاء", "قطع"),
                callTitleKeywords = setOf("مكالمة", "اتصال")
            ),
            // 12. Japanese
            LanguageCallKeywords(
                languageCode = "ja",
                languageName = "Japanese",
                hangupKeywords = setOf("拒否", "切る", "終了", "キャンセル"),
                callTitleKeywords = setOf("通話", "着信", "電話")
            ),
            // 13. Korean
            LanguageCallKeywords(
                languageCode = "ko",
                languageName = "Korean",
                hangupKeywords = setOf("거절", "끊기", "종료", "취소"),
                callTitleKeywords = setOf("통화", "전화", "수신")
            ),
            // 14. Turkish
            LanguageCallKeywords(
                languageCode = "tr",
                languageName = "Turkish",
                hangupKeywords = setOf("kapat", "reddet", "sonlandır", "sonlandir", "bitir", "iptal"),
                callTitleKeywords = setOf("arama", "çağrı", "cagri")
            ),
            // 15. Polish
            LanguageCallKeywords(
                languageCode = "pl",
                languageName = "Polish",
                hangupKeywords = setOf("odrzuć", "odrzuc", "rozłącz", "rozlacz", "zakończ", "zakoncz", "anuluj"),
                callTitleKeywords = setOf("połączenie", "polaczenie", "rozmowa")
            ),
            // 16. Bengali
            LanguageCallKeywords(
                languageCode = "bn",
                languageName = "Bengali",
                hangupKeywords = setOf("কাটুন", "বাতিল", "প্রত্যাখ্যান"),
                callTitleKeywords = setOf("কল")
            ),
            // 17. Indonesian
            LanguageCallKeywords(
                languageCode = "id",
                languageName = "Indonesian",
                hangupKeywords = setOf("tutup", "tolak", "akhiri", "batal"),
                callTitleKeywords = setOf("panggilan", "telepon")
            )
        )

        /**
         * N-06: whole-word matching, never `contains`.
         *
         * The keyword sets are short common verbs -- "end", "fin", "cancel", "tutup" -- and
         * `title.contains(keyword)` matched them inside other words: "Send" contains "end",
         * "Responder" contains "end", "finish" contains "fin". A plain message notification with
         * a Send or Reply action was therefore classified as a CALL, and its action was cached as
         * the hangup PendingIntent that CallAutoHangupManager fires unattended. That is the U-12
         * hole reached through a different door.
         *
         * Scripts without spaces (Chinese, Japanese, Korean, Hindi, Bengali, Arabic) have no word
         * boundaries to speak of, so for those a substring is the only available signal and is
         * accepted -- but only as CONFIRMATION of a structured signal, never on its own.
         */
        fun matchesKeyword(title: String, keywords: Set<String>): Boolean {
            if (title.isBlank()) return false
            val lower = title.lowercase()
            val words = lower.split(WORD_SEPARATORS).filter { it.isNotBlank() }
            return keywords.any { keyword ->
                if (keyword.any { it.isLetter() && it.code > 0x2E7F }) {
                    // CJK and other scripts that do not separate words: substring is all there is.
                    lower.contains(keyword)
                } else {
                    words.any { it == keyword }
                }
            }
        }

        // \p{M} matters: Devanagari and Bengali vowel signs are combining MARKS, not letters, so
        // without it "काटें" splits into "क" and "ट" and never matches its own keyword.
        private val WORD_SEPARATORS = Regex("[^\\p{L}\\p{N}\\p{M}]+")

        val ALL_HANGUP_KEYWORDS: Set<String> = SUPPORTED_CALL_LANGUAGES
            .flatMap { it.hangupKeywords }
            .map { it.lowercase() }
            .toSet()

        val ALL_CALL_TITLE_KEYWORDS: Set<String> = SUPPORTED_CALL_LANGUAGES
            .flatMap { it.callTitleKeywords }
            .map { it.lowercase() }
            .toSet()

        fun isCallNotification(sbn: StatusBarNotification): Boolean {
            val notification = sbn.notification ?: return false
            val extras = notification.extras

            // 1. Android 12+ (API 31+): Notification.CallStyle metadata and extras
            if (extras != null) {
                val template = extras.getString(Notification.EXTRA_TEMPLATE)
                if (template != null && template.contains("CallStyle", ignoreCase = true)) {
                    return true
                }
                if (extras.containsKey("android.callType") ||
                    extras.containsKey("android.hangUpIntent") ||
                    extras.containsKey("android.declineIntent")
                ) {
                    return true
                }
            }

            // 2. Android 8+ (API 26+): Check channel ID against known WhatsApp call channel IDs
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channelId = notification.channelId
                if (channelId != null && (channelId in CALL_CHANNEL_IDS ||
                            channelId.contains("call", ignoreCase = true) ||
                            channelId.contains("voip", ignoreCase = true))) {
                    return true
                }
            }

            // 3. Category check (CATEGORY_CALL is standard Android framework metadata)
            if (notification.category == Notification.CATEGORY_CALL) {
                return true
            }

            // 4. Android 9+ (API 28+): Check Semantic Action on notification actions
            val actions = notification.actions
            if (actions != null && actions.isNotEmpty()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    for (action in actions) {
                        if (action.semanticAction == Notification.Action.SEMANTIC_ACTION_DELETE) {
                            return true
                        }
                    }
                }

                // 5. A hangup-shaped action title, matched on whole words, on an ONGOING
                // notification.
                //
                // N-06: two independent reasons a chat notification no longer lands here. Its
                // Send / Reply / Responder action no longer matches "end" or "fin" as a
                // substring, and a message notification is not ongoing while a call notification
                // is. Deliberately NOT also requiring a localised call word in the title: a real
                // WhatsApp call notification is titled with the CALLER'S NAME, so demanding
                // "llamada" there would lose the very calls this exists to hang up.
                val isOngoing = (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
                val hasHangupAction = actions.any { action ->
                    matchesKeyword(action.title?.toString() ?: "", ALL_HANGUP_KEYWORDS)
                }
                if (isOngoing && hasHangupAction) {
                    recordKeywordFallback("isCallNotification: action hangup keyword")
                    return true
                }
            }

            // 6. Fallback: an ongoing notification whose title names a call.
            val isCallTitle = isOngoingCallShaped(notification, extras) && actions?.isNotEmpty() == true
            if (isCallTitle) {
                recordKeywordFallback("isCallNotification: call title keyword")
            }
            return isCallTitle
        }

        /** An ongoing notification whose title names a call, in any supported language. */
        private fun isOngoingCallShaped(notification: Notification, extras: android.os.Bundle?): Boolean {
            val isOngoing = (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
            if (!isOngoing) return false
            val title = extras?.getString(Notification.EXTRA_TITLE) ?: return false
            return matchesKeyword(title, ALL_CALL_TITLE_KEYWORDS)
        }

        /** Action titles that answer a ringing call, in the languages the hang-up table covers. */
        private val ANSWER_KEYWORDS: Set<String> = setOf(
            "answer", "accept", "contestar", "responder", "aceptar", "atender", "répondre",
            "accepter", "annehmen", "rispondi", "accetta", "aceitar", "opnemen", "beantwoorden",
            "ответить", "принять", "接听", "接聽", "応答", "받기", "cevapla", "odbierz", "jawab", "উত্তর"
        )

        /**
         * B-01: whether a call notification is an incoming call that has not been answered yet.
         *
         * A ringing call carries an answer route: CallStyle's answer intent (or a decline intent
         * with no hang-up intent), a full-screen intent, an action with the CALL semantic, or an
         * action titled "answer". An ongoing call carries none of these.
         */
        fun isRingingIncomingCall(notification: Notification?): Boolean {
            if (notification == null) return false
            val extras = notification.extras
            if (extras != null) {
                if (extras.containsKey("android.answerIntent")) return true
                if (extras.containsKey("android.declineIntent") && !extras.containsKey("android.hangUpIntent")) return true
            }
            if (notification.fullScreenIntent != null) return true
            val actions = notification.actions ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                actions.any { it.semanticAction == Notification.Action.SEMANTIC_ACTION_CALL }
            ) {
                return true
            }
            val hasAnswerKeyword = actions.any { matchesKeyword(it.title?.toString() ?: "", ANSWER_KEYWORDS) }
            if (hasAnswerKeyword) {
                recordKeywordFallback("isRingingIncomingCall: action answer keyword")
                return true
            }
            return false
        }

        fun extractHangupPendingIntent(notification: Notification?): PendingIntent? {
            if (notification == null) return null
            val extras = notification.extras

            // Priority 1: Android 12+ (API 31+) CallStyle semantic extras
            // EXTRA_HANG_UP_INTENT is used for ongoing calls, EXTRA_DECLINE_INTENT for incoming calls
            if (extras != null) {
                // B-01: never the decline intent. It only exists on a ringing call, and firing it
                // rejects the call instead of ending one the senior left running.
                val callStyleHangUp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    extras.getParcelable(Notification.EXTRA_HANG_UP_INTENT, PendingIntent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    extras.getParcelable<PendingIntent>("android.hangUpIntent")
                }
                if (callStyleHangUp != null) {
                    return callStyleHangUp
                }
            }

            val actions = notification.actions ?: return null
            if (actions.isEmpty()) return null

            // Priority 2: Android 9+ (API 28+) semantic action check (SEMANTIC_ACTION_DELETE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                for (action in actions) {
                    if (action.semanticAction == Notification.Action.SEMANTIC_ACTION_DELETE) {
                        action.actionIntent?.let { return it }
                    }
                }
            }

            // Priority 3: Multilingual keyword matching on action titles
            // Skip non-hangup semantic actions (e.g. Reply, Mute) on Android 9+
            for (action in actions) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val semantic = action.semanticAction
                    if (semantic == Notification.Action.SEMANTIC_ACTION_REPLY ||
                        semantic == Notification.Action.SEMANTIC_ACTION_MUTE ||
                        semantic == Notification.Action.SEMANTIC_ACTION_CALL ||
                        semantic == Notification.Action.SEMANTIC_ACTION_UNMUTE
                    ) {
                        continue
                    }
                }

                if (matchesKeyword(action.title?.toString() ?: "", ALL_HANGUP_KEYWORDS)) {
                    recordKeywordFallback("extractHangupPendingIntent: action hangup keyword")
                    action.actionIntent?.let { return it }
                }
            }

            // U-12: no guessing. Two fallbacks used to live here -- "if there is only one action it
            // must be hangup" and "otherwise take the last one" -- and the auto-hangup daemon fires
            // whatever this returns, unattended, without the senior touching anything.
            //
            // A notification action is an arbitrary PendingIntent belonging to another app. Firing
            // an unidentified one on a WhatsApp notification could mean answering a video call,
            // deleting a chat, or anything else a future WhatsApp build puts last. Returning null
            // means the hangup does not happen, which is recoverable; pressing an unknown button on
            // the user's behalf is not.
            Log.w(TAG, "No hangup action could be identified on this notification; refusing to guess")
            return null
        }
    }
}
