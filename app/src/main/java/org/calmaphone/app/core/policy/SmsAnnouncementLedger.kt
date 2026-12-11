package org.calmaphone.app.core.policy

/**
 * Remembers when Calma last announced an incoming SMS itself.
 *
 * B-05: the stock SMS app's notifications used to be removed whenever the Calma SMS app exists,
 * because Calma announces the same message. But Calma only sees plain SMS (SMS_RECEIVED): MMS
 * (photos, group texts) and RCS chats reach the stock app alone, and removing their notifications
 * made those messages vanish. A stock notification is now treated as a duplicate only when Calma
 * announced an SMS moments before it.
 */
object SmsAnnouncementLedger {

    /** How long after Calma's announcement a stock SMS notification counts as its duplicate. */
    const val DUPLICATE_WINDOW_MS = 120_000L

    @Volatile
    private var lastAnnouncedAt: Long = NEVER

    /** Called with nothing, after an announcement, so a listener can sweep what is on screen. */
    @Volatile
    var onAnnounced: (() -> Unit)? = null

    /** @param nowElapsed `SystemClock.elapsedRealtime()`. */
    fun recordAnnouncement(nowElapsed: Long) {
        lastAnnouncedAt = nowElapsed
        try {
            onAnnounced?.invoke()
        } catch (e: Exception) {
            // A sweep that fails must not break SMS reception.
            android.util.Log.w("SmsAnnouncementLedger", "onAnnounced sweep callback failed", e)
        }
    }

    /** @param nowElapsed `SystemClock.elapsedRealtime()`. */
    fun announcedRecently(nowElapsed: Long): Boolean {
        val last = lastAnnouncedAt
        return last != NEVER && nowElapsed - last in 0..DUPLICATE_WINDOW_MS
    }

    /** Test hook. */
    fun reset() {
        lastAnnouncedAt = NEVER
        onAnnounced = null
    }

    private const val NEVER = Long.MIN_VALUE
}
