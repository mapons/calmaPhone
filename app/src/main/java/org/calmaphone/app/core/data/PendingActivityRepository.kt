package org.calmaphone.app.core.data

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.provider.Telephony
import android.util.Log
import org.calmaphone.app.core.contracts.IDeviceSettings
import org.calmaphone.app.core.data.model.SimpleSms
import org.calmaphone.app.core.policy.Distribution
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.calmaphone.app.core.util.catchSuspendNonCancellation

/**
 * Snapshot of pending user activity across communication channels.
 */
data class PendingCounts(
    val missedCalls: Int = 0,
    val unreadSms: Int = 0,
    val recentMissedCalls: List<CallHistoryEntry> = emptyList(),
    val unreadSmsList: List<SimpleSms> = emptyList()
)

/**
 * T-217 (R-04): the Home's missed-call and unread-message cards count what arrived since the
 * senior last opened the history. An unset mark (0) counted the phone's whole call log, so the
 * first Home after setting Calma up on a phone already in use said "99 missed calls" about calls
 * from months before. Setup starts both marks when it completes, once; opening the history moves
 * them as before.
 */
suspend fun startPendingActivityFromNow(store: SettingsStore, now: Long = System.currentTimeMillis()) {
    if (store.read(SettingsCatalog.CALL_HISTORY_VIEWED_AT) == 0L) {
        store.set(SettingsCatalog.CALL_HISTORY_VIEWED_AT, now)
    }
    if (store.read(SettingsCatalog.MESSAGES_VIEWED_AT) == 0L) {
        store.set(SettingsCatalog.MESSAGES_VIEWED_AT, now)
    }
}

/**
 * Single source of truth for missed calls and unread SMS counts and lists.
 */
interface IPendingActivityRepository {
    val pendingCounts: StateFlow<PendingCounts>
    fun refresh()
}

/**
 * Observer-driven repository for missed calls and unread SMS messages.
 *
 * Exposes a shared [StateFlow] consumed by Home, LockScreen, and Dialer,
 * driven by system [ContentObserver]s on both providers and timestamps in [IDeviceSettings].
 */
class PendingActivityRepository(
    private val context: Context,
    private val callLogRepository: CallLogRepository,
    private val smsRepository: SmsRepository,
    private val deviceSettings: IDeviceSettings,
    coroutineScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : IPendingActivityRepository, AutoCloseable {

    private val job = SupervisorJob(coroutineScope.coroutineContext[Job])
    private val scope = CoroutineScope(coroutineScope.coroutineContext + job)

    private val _pendingCounts = MutableStateFlow(PendingCounts())
    override val pendingCounts: StateFlow<PendingCounts> = _pendingCounts.asStateFlow()

    private val refreshRequests = Channel<Unit>(Channel.CONFLATED)

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            refresh()
        }
    }

    @Volatile
    private var callLogRegistered = false
    @Volatile
    private var smsRegistered = false

    init {
        scope.launch(ioDispatcher) {
            for (request in refreshRequests) {
                queryAndPublish()
            }
        }

        scope.launch {
            deviceSettings.callHistoryViewedAt.collect {
                refresh()
            }
        }

        scope.launch {
            deviceSettings.messagesViewedAt.collect {
                refresh()
            }
        }

        scope.launch {
            callLogRepository.localChanges.collect {
                refresh()
            }
        }

        ensureObserversRegistered()
        refresh()
    }

    override fun refresh() {
        ensureObserversRegistered()
        refreshRequests.trySend(Unit)
    }

    private fun ensureObserversRegistered() {
        if (Distribution.SYSTEM_CALL_LOG_SUPPORTED && !callLogRegistered) {
            try {
                context.contentResolver.registerContentObserver(
                    CallLog.Calls.CONTENT_URI,
                    true,
                    observer
                )
                callLogRegistered = true
            } catch (e: Exception) {
                Log.w(TAG, "Could not register CallLog ContentObserver (permission missing?)", e)
            }
        }
        if (Distribution.SMS_FEATURE_SUPPORTED && !smsRegistered) {
            try {
                context.contentResolver.registerContentObserver(
                    Telephony.Sms.CONTENT_URI,
                    true,
                    observer
                )
                smsRegistered = true
            } catch (e: Exception) {
                Log.w(TAG, "Could not register SMS ContentObserver (permission missing?)", e)
            }
        }
    }

    private suspend fun queryAndPublish() = withContext(ioDispatcher) {
        try {
            val historyViewedAt = deviceSettings.callHistoryViewedAtNow()
            val missedCalls = catchSuspendNonCancellation(TAG, "Failed to query missed calls") {
                callLogRepository.getMissedCallsSince(historyViewedAt, limit = 99)
            } ?: emptyList()

            val messagesViewedAt = deviceSettings.messagesViewedAtNow()
            val unreadSms = if (Distribution.SMS_FEATURE_SUPPORTED) {
                catchSuspendNonCancellation(TAG, "Failed to query unread SMS") {
                    smsRepository.getUnreadSince(messagesViewedAt, limit = 99)
                } ?: emptyList()
            } else {
                emptyList()
            }

            _pendingCounts.value = PendingCounts(
                missedCalls = missedCalls.size,
                unreadSms = unreadSms.size,
                recentMissedCalls = missedCalls,
                unreadSmsList = unreadSms
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error querying pending activity counts", e)
        }
    }

    override fun close() {
        job.cancel()
        try {
            context.contentResolver.unregisterContentObserver(observer)
        } catch (e: Exception) {
            Log.w(TAG, "Error unregistering ContentObserver", e)
        }
    }

    companion object {
        private const val TAG = "PendingActivityRepo"
    }
}
