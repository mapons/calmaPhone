package org.calmaphone.app.core.telephony

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import android.util.Log
import org.calmaphone.app.core.di.AppContainerProvider
import org.calmaphone.app.core.telephony.model.ActiveCallState
import kotlinx.coroutines.launch

/**
 * DIRECT-BOOT EVALUATION (RB-15 / T-135):
 * Evaluated whether [CallReceiver] can be declared `android:directBootAware="true"`.
 *
 * Conclusion: Not feasible under the current storage and security architecture.
 *
 * Reasons:
 * 1. Storage encryption boundary: Before first unlock, Credential Encrypted (CE) storage is locked.
 *    AppContainer and its dependencies (SettingsStore, PinSecurityManager, ContactsRepository)
 *    are housed in CE storage and fail or throw if accessed in direct-boot mode.
 * 2. ContactsContract unavailable: Filtering incoming calls relies on contact lookup, which requires
 *    CE storage access to the system contacts database.
 * 3. Pre-unlock incoming calls are handled by Android's system keyguard telephony layer until the
 *    device is unlocked.
 */
class CallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        try {
            val container = (context.applicationContext as? AppContainerProvider)?.container ?: return

            if (intent.action == "org.calmaphone.app.ACTION_TEST_CALL") {
                // Debug builds only: receiver is exported and any app could
                // trigger a fake call screen in production.
                if (!org.calmaphone.app.BuildConfig.DEBUG) {
                    Log.w(TAG, "ACTION_TEST_CALL ignored in production build")
                    return
                }
                val type = intent.getStringExtra("type") ?: "ringing"
                val number = intent.getStringExtra("number") ?: "600123456"
                val contact = container.contactsRepository.getContacts().firstOrNull { it.phoneNumber.contains(number) }
                val name = contact?.name ?: "María (Hija)"
                val photoUri = contact?.photoUri

                if (type == "ringing") {
                    container.telephonyCallManager.updateCallState(
                        ActiveCallState.Ringing(
                            callerName = name,
                            callerNumber = number,
                            photoUri = photoUri
                        )
                    )
                } else if (type == "ongoing") {
                    container.telephonyCallManager.updateCallState(
                        ActiveCallState.Ongoing(
                            contactName = name,
                            contactNumber = number,
                            photoUri = photoUri
                        )
                    )
                } else {
                    container.telephonyCallManager.updateCallState(null)
                }
                return
            }

            if (intent.action == TelephonyManager.ACTION_PHONE_STATE_CHANGED) {
                val stateStr = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
                // Deprecated: on Android 10+ only default dialer receives number here.
                // Fallback receiver; primary path is CalmaInCallService.
                @Suppress("DEPRECATION")
                val incomingNumber = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER) ?: ""

                // N-07: the CACHE, not a provider query. onReceive is delivered on the main thread
                // and getContactByNumber runs a blocking query over the whole phone table behind a
                // 30 s cache an idle phone always misses -- the same trap C-03 removed from the
                // InCallService. This receiver is only the fallback path anyway: when the
                // InCallService is bound it owns the identity and resolves it off the main thread.
                val contact = container.contactsRepository.getCachedContactByNumber(incomingNumber)
                val contactName = contact?.name ?: if (incomingNumber.isNotBlank()) incomingNumber else context.getString(org.calmaphone.app.R.string.unknown_caller)
                val photoUri = contact?.photoUri

                Log.d(TAG, "Telephony state: $stateStr (number present: ${incomingNumber.isNotBlank()})")

                val isDefaultDialer = CalmaInCallService.isDefaultDialer(context)

                when (stateStr) {
                    TelephonyManager.EXTRA_STATE_RINGING -> {
                        // 1. Evaluate Call Filtering:
                        // Note: on Android 9+ incomingNumber is often null/blank in PHONE_STATE broadcasts.
                        // Primary call filtering MUST occur in CalmaInCallService / CalmaCallScreeningService
                        // where the actual Telecom Call object and its real number are present.
                        // Never hang up on an empty broadcast number, as that kills valid favorite calls.
                        //
                        // Fallback only, while the InCallService is NOT bound. When it is bound it has
                        // already judged this call in onCallAdded, and hangupCall() would disconnect
                        // `activeCall` -- the call ALREADY in progress, not the one ringing on call
                        // waiting -- so blocking a spam call dropped the family call under it.
                        if (incomingNumber.isNotBlank() && CalmaInCallService.activeInCallService == null) {
                            // N-07: no runBlocking; the mode comes from the in-memory snapshot.
                            val isAllowed = CallFilterGate.allows(context, incomingNumber)

                            if (!isAllowed) {
                                Log.i(TAG, "Incoming call blocked by the call filter (receiver path)")
                                CalmaInCallService.hangupCall(context)
                                return
                            }
                        }

                        // C-26: the auto-handsfree block used to live here, on RINGING, where it
                        // waited 800 ms and ANSWERED the call before forcing the speaker on. The
                        // setting is presented everywhere as a speakerphone convenience for the
                        // hearing impaired -- nothing in its UI mentions answering -- so a caregiver
                        // enabling it silently turned the device into an always-answering speakerphone
                        // that connected every spam and scam call before the senior could decline.
                        // The speaker half now lives in the OFFHOOK branch, which is exactly "when
                        // answering or starting calls", as the setting claims.

                        // 2. C-21: publish only when the InCallService is not bound. It holds the
                        // Telecom Call and has already resolved the real name and photo; this branch
                        // knows less, and used to overwrite it. isDefaultDialer was the wrong
                        // predicate -- it is true exactly when the InCallService owns the state.
                        if (CalmaInCallService.activeInCallService == null) {
                            container.telephonyCallManager.updateCallState(
                                ActiveCallState.Ringing(
                                    callerName = contactName,
                                    callerNumber = incomingNumber,
                                    photoUri = photoUri
                                ),
                                CallStateArbiter.Source.RECEIVER
                            )
                        }
                    }
                    TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                        if (CalmaInCallService.activeInCallService == null) {
                            // C-21: for an outbound call EXTRA_INCOMING_NUMBER is absent, so this used
                            // to post "Numero Desconocido" over the name the InCallService resolved.
                            container.telephonyCallManager.updateCallState(
                                ActiveCallState.Ongoing(
                                    contactName = contactName,
                                    contactNumber = incomingNumber,
                                    photoUri = photoUri
                                ),
                                CallStateArbiter.Source.RECEIVER
                            )
                        }
                        if (!isDefaultDialer) {
                            // C-26: automatic hands-free, doing what the setting actually promises --
                            // the speaker comes on when a call is picked up or an outgoing one
                            // connects, never before. Only when we are NOT the default dialer: in that
                            // configuration CalmaInCallService.updateCallState already engages the
                            // speaker at STATE_ACTIVE, and doing it twice would fight over the route.
                            // N-07: read synchronously from the settings snapshot rather than
                            // blocking this main-thread broadcast on DataStore.
                            val autoHandsfree = container.pinSecurityManager.autoHandsfreeEnabledNow()
                            if (autoHandsfree) {
                                CalmaInCallService.setSpeakerphone(context, true)
                            }
                        }
                    }
                    TelephonyManager.EXTRA_STATE_IDLE -> {
                        // C-28: this cleared unconditionally, wiping the ActiveCallState.Error that
                        // CalmaInCallService posts for a busy or rejected line -- in the same breath it
                        // was set, which made the whole error screen unreachable. The arbiter now
                        // refuses the write while the InCallService owns the state, with a grace window
                        // so a genuinely stale state still clears.
                        container.telephonyCallManager.updateCallState(null, CallStateArbiter.Source.RECEIVER)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected error in onReceive", e)
        }
    }

    companion object {
        private const val TAG = "CallReceiver"
    }
}
