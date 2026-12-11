package org.calmaphone.app.core.dev

import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import org.calmaphone.app.CalmaLauncherApp
import org.calmaphone.app.IncomingMessageAlert
import org.calmaphone.app.R
import kotlinx.coroutines.launch

/**
 * Simulates an incoming SMS on a physical phone, where `adb emu sms send` does not exist and the
 * real `SMS_RECEIVED` broadcast is protected.
 *
 * It does the two things a real message causes:
 *  1. writes an unread row into the SMS inbox, which is what the stock SMS app does and what the
 *     Home card, the lock-screen card and the Messages screen read (they observe the provider);
 *  2. runs the same alert path as `SmsBroadcastReceiver` (contact lookup, tone, Home refresh).
 *
 * Writing the inbox needs the WRITE_SMS app-op, which simulate_sms.sh grants first. The result
 * data reports whether the row was written.
 *
 *   adb shell am broadcast -a org.calmaphone.app.SIMULATE_SMS -n org.calmaphone.app/.core.dev.SimulateSmsReceiver \
 *       --es from "+34612345678" --es body "Hello"
 *
 * With `--ez clean true` it instead deletes every message this app wrote (the provider records the
 * writing package as `creator`), leaving real messages alone.
 */
class SimulateSmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_SIMULATE_SMS) return
        if (intent.getBooleanExtra(EXTRA_CLEAN, false)) {
            val deleted = deleteSimulated(context)
            resultData = "deleted $deleted"
            return
        }
        val from = intent.getStringExtra(EXTRA_FROM).orEmpty().ifBlank { DEFAULT_FROM }
        val body = intent.getStringExtra(EXTRA_BODY).orEmpty().ifBlank { DEFAULT_BODY }
        val app = context.applicationContext as CalmaLauncherApp

        val pending = goAsync()
        app.appScope.launch {
            try {
                val stored = insertIntoInbox(context, from, body)
                val senderName = try {
                    app.container.contactsRepository.getContactNameByNumber(from)
                } catch (e: Exception) {
                    from
                }
                app.triggerIncomingMessageAlert(
                    IncomingMessageAlert(
                        senderName = senderName.ifBlank { context.getString(R.string.unknown_contact) },
                        senderNumber = from,
                        messageBody = body
                    )
                )
                pending.resultCode = if (stored) RESULT_STORED else RESULT_ALERT_ONLY
                pending.resultData = if (stored) "stored" else "alert-only"
            } catch (e: Exception) {
                Log.e(TAG, "Simulated SMS failed", e)
                pending.resultData = "error: ${e.javaClass.simpleName}"
            } finally {
                pending.finish()
            }
        }
    }

    private fun deleteSimulated(context: Context): Int = try {
        context.contentResolver.delete(
            Telephony.Sms.CONTENT_URI,
            "${Telephony.Sms.CREATOR} = ?",
            arrayOf(context.packageName)
        )
    } catch (e: Exception) {
        Log.w(TAG, "Could not delete the simulated messages", e)
        -1
    }

    /** True when the provider accepted the row. A refused write returns null or a dummy uri. */
    private fun insertIntoInbox(context: Context, from: String, body: String): Boolean {
        val values = ContentValues().apply {
            put(Telephony.Sms.ADDRESS, from)
            put(Telephony.Sms.BODY, body)
            put(Telephony.Sms.DATE, System.currentTimeMillis())
            put(Telephony.Sms.READ, 0)
            put(Telephony.Sms.SEEN, 0)
            put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX)
        }
        return try {
            val uri = context.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values)
            val id = uri?.lastPathSegment?.toLongOrNull()
            id != null && id > 0
        } catch (e: Exception) {
            Log.w(TAG, "The SMS provider refused the simulated message", e)
            false
        }
    }

    companion object {
        private const val TAG = "SimulateSmsReceiver"
        const val ACTION_SIMULATE_SMS = "org.calmaphone.app.SIMULATE_SMS"
        const val EXTRA_FROM = "from"
        const val EXTRA_BODY = "body"
        const val EXTRA_CLEAN = "clean"
        private const val DEFAULT_FROM = "+34612345678"
        private const val DEFAULT_BODY = "Test message"
        private const val RESULT_STORED = 1
        private const val RESULT_ALERT_ONLY = 2
    }
}
