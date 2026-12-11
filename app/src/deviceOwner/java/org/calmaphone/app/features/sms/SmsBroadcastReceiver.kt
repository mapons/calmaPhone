package org.calmaphone.app.features.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import org.calmaphone.app.IncomingMessageAlert
import org.calmaphone.app.CalmaLauncherApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SmsBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val messages = try {
            Telephony.Sms.Intents.getMessagesFromIntent(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Error reading the received SMS", e)
            null
        }
        if (messages.isNullOrEmpty()) return
        // B-05: lets the notification listener recognise the stock SMS app's popup for this
        // message as a duplicate, and only this one.
        org.calmaphone.app.core.policy.SmsAnnouncementLedger.recordAnnouncement(android.os.SystemClock.elapsedRealtime())

        val senderNumber = messages[0].originatingAddress.orEmpty()
        val messageBody = messages.joinToString("") { it.messageBody ?: "" }
        val app = context.applicationContext as CalmaLauncherApp

        // N-07: onReceive runs on the MAIN thread, and resolving the sender is a ContentProvider
        // query over the whole phone table. Doing it inline stalled the UI thread on every
        // arriving message. goAsync keeps the receiver alive while the lookup runs elsewhere.
        val pending = goAsync()
        // M-05: the application's scope. goAsync already bounds the work, but the scope it ran in
        // was created here and owned by nobody.
        app.appScope.launch {
            try {
                val contact = try {
                    app.container.contactsRepository.getContactByNumber(senderNumber)
                } catch (e: Exception) {
                    null
                }
                val isKnownContact = contact != null
                val antiSmishingEnabled = try {
                    app.container.pinSecurityManager.smsAntiSmishingEnabledNow()
                } catch (e: Exception) {
                    true
                }
                if (org.calmaphone.app.core.policy.SmsSecurityFilter.shouldSuppressAlert(
                        enabled = antiSmishingEnabled,
                        isKnownContact = isKnownContact,
                        body = messageBody
                    )
                ) {
                    Log.i(TAG, "Suppressed incoming SMS alert from unknown sender containing link (anti-smishing)")
                    return@launch
                }

                val senderName = contact?.name ?: senderNumber
                Log.d(TAG, "SMS received (sender resolved: $isKnownContact)")
                app.triggerIncomingMessageAlert(
                    IncomingMessageAlert(
                        senderName = senderName.ifBlank {
                            context.getString(org.calmaphone.app.R.string.unknown_contact)
                        },
                        senderNumber = senderNumber,
                        messageBody = messageBody
                    )
                )
            } catch (e: Exception) {
                Log.e(TAG, "Error processing received SMS", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "SmsBroadcastReceiver"
    }
}
