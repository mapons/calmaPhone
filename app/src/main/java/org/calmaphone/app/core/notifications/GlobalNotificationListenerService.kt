package org.calmaphone.app.core.notifications

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.app.NotificationManagerCompat
import org.calmaphone.app.core.di.AppContainerProvider
import org.calmaphone.app.core.policy.Distribution
import org.calmaphone.app.core.policy.NotificationFilterPolicy
import org.calmaphone.app.core.policy.SmsAnnouncementLedger
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore

/**
 * Global notification listener service responsible for system-wide notification filtering
 * according to caregiver policies.
 *
 * Not declared in the manifest on its own (A-13): CalmaWaNotificationService extends it and is the
 * app's single listener, so the caregiver sees one row in Android's Notification access screen.
 */
open class GlobalNotificationListenerService : NotificationListenerService() {

    protected open val settingsStore: SettingsStore?
        get() = (application as? AppContainerProvider)?.container?.settingsStore

    override fun onListenerConnected() {
        super.onListenerConnected()
        onConnected()
        // B-05: the stock SMS app may post its notification before Calma's receiver runs, so the
        // screen is swept again once Calma has announced the message.
        SmsAnnouncementLedger.onAnnounced = { sweepActiveNotifications() }
        sweepActiveNotifications()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        onDisconnected()
        SmsAnnouncementLedger.onAnnounced = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        super.onNotificationPosted(sbn)
        applyNotificationFilter(sbn)
    }

    /**
     * Applies the filter to what is already on screen. Notifications posted while the listener was
     * unbound (boot, process restart, access just granted) never reach [onNotificationPosted].
     */
    protected fun sweepActiveNotifications() {
        try {
            activeNotifications?.forEach { applyNotificationFilter(it) }
        } catch (e: Exception) {
            Log.w(TAG, "Could not read the active notifications", e)
        }
    }

    private fun defaultSmsPackage(): String? = try {
        Telephony.Sms.getDefaultSmsPackage(this)
    } catch (e: Exception) {
        null
    }

    /**
     * The stock SMS apps whose popups the Calma SMS app replaces, if this build has one.
     *
     * B-05: empty unless Calma announced an SMS moments ago. Otherwise the notification is an MMS
     * or an RCS chat that Calma never showed, and removing it made the message vanish.
     */
    private fun replacedSmsPackages(): Set<String> {
        if (!SmsAnnouncementLedger.announcedRecently(android.os.SystemClock.elapsedRealtime())) return emptySet()
        val defaultSms = try {
            Telephony.Sms.getDefaultSmsPackage(this)
        } catch (e: Exception) {
            null
        }
        return NotificationFilterPolicy.smsAppsReplacedByCalma(Distribution.SMS_FEATURE_SUPPORTED, defaultSms)
    }

    /** Removes a notification the filter rejected. A seam so tests can record the removals. */
    protected open fun cancelFiltered(key: String) {
        cancelNotification(key)
    }

    /**
     * The caregiver's notification filter (N-09).
     *
     * Intercepts incoming notifications and cancels unwanted notifications from non-whitelisted packages.
     * @return true when the notification was filtered/removed and should not be processed further.
     */
    protected fun applyNotificationFilter(sbn: StatusBarNotification): Boolean {
        val store = settingsStore ?: return false
        val verdict = NotificationFilterPolicy.verdictFor(
            packageName = sbn.packageName,
            filterEnabled = store.now(SettingsCatalog.NOTIFICATION_FILTER_ENABLED),
            allowedPackages = store.now(SettingsCatalog.NOTIFICATION_ALLOWED_PACKAGES),
            category = sbn.notification?.category,
            isOngoing = sbn.isOngoing || sbn.notification?.flags?.and(Notification.FLAG_FOREGROUND_SERVICE) != 0,
            replacedPackages = replacedSmsPackages(),
            defaultSmsPackage = defaultSmsPackage(),
            // T-305: the setting, not the premium state. Calma WA needs WhatsApp's notifications
            // for its unread counts, so the filter must never remove them while it is on.
            calmaWaEnabled = store.now(SettingsCatalog.CALMA_WA_ENABLED)
        )

        return when (verdict) {
            NotificationFilterPolicy.Verdict.ALLOW -> false

            NotificationFilterPolicy.Verdict.REMOVE -> {
                try {
                    cancelFiltered(sbn.key)
                } catch (e: Exception) {
                    Log.w(TAG, "Could not cancel a filtered notification", e)
                }
                true
            }

            NotificationFilterPolicy.Verdict.KEEP_UNCANCELLABLE -> false
        }
    }

    companion object {
        private const val TAG = "GlobalNotifListener"
        const val DISCONNECT_ALERT_THRESHOLD_MS = 30_000L
        const val MAX_REBIND_ATTEMPTS = 3

        @Volatile
        var isConnected: Boolean = false
            internal set

        @Volatile
        var disconnectedSinceElapsedMs: Long? = null
            internal set

        @Volatile
        var rebindAttempts: Int = 0
            internal set

        internal var rebindRequester: ((Context) -> Boolean)? = null

        @VisibleForTesting
        internal var isEnabledInSettingsOverride: Boolean? = null

        fun onConnected() {
            isConnected = true
            disconnectedSinceElapsedMs = null
            rebindAttempts = 0
            Log.i(TAG, "Notification listener connected")
        }

        fun onDisconnected(elapsedRealtime: Long = SystemClock.elapsedRealtime()) {
            isConnected = false
            if (disconnectedSinceElapsedMs == null) {
                disconnectedSinceElapsedMs = elapsedRealtime
            }
            Log.w(TAG, "Notification listener disconnected at $elapsedRealtime")
        }

        fun isEnabledInSettings(context: Context): Boolean {
            isEnabledInSettingsOverride?.let { return it }
            return try {
                NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
            } catch (e: Exception) {
                false
            }
        }

        /**
         * Checks listener binding and requests rebind if enabled in settings but disconnected > 30s.
         * Capped to [MAX_REBIND_ATTEMPTS] to prevent battery spin on aggressive OEMs.
         * @return true if a rebind was requested on this pass.
         */
        fun checkAndRequestRebind(
            context: Context,
            nowElapsedMs: Long = SystemClock.elapsedRealtime()
        ): Boolean {
            if (!isEnabledInSettings(context)) {
                disconnectedSinceElapsedMs = null
                rebindAttempts = 0
                return false
            }

            if (isConnected) {
                disconnectedSinceElapsedMs = null
                rebindAttempts = 0
                return false
            }

            val disconnectStart = disconnectedSinceElapsedMs ?: run {
                disconnectedSinceElapsedMs = nowElapsedMs
                nowElapsedMs
            }

            val elapsedDisconnected = nowElapsedMs - disconnectStart
            if (elapsedDisconnected >= DISCONNECT_ALERT_THRESHOLD_MS) {
                if (rebindAttempts < MAX_REBIND_ATTEMPTS) {
                    rebindAttempts++
                    Log.i(TAG, "Requesting notification listener rebind (attempt $rebindAttempts / $MAX_REBIND_ATTEMPTS)")
                    return rebindRequester?.invoke(context) ?: requestRebindInternal(context)
                } else {
                    Log.w(TAG, "Notification listener disconnected > 30s but max rebind attempts reached ($rebindAttempts)")
                }
            }
            return false
        }

        private fun requestRebindInternal(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                try {
                    val intent = Intent(NotificationListenerService.SERVICE_INTERFACE).setPackage(context.packageName)
                    val componentName = context.packageManager.queryIntentServices(intent, 0)
                        .firstOrNull()?.serviceInfo?.let { ComponentName(it.packageName, it.name) }
                        ?: ComponentName(context, GlobalNotificationListenerService::class.java)
                    requestRebind(componentName)
                    return true
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to call NotificationListenerService.requestRebind", e)
                }
            }
            return false
        }

        /**
         * Whether the listener is currently in an alertable degraded state
         * (enabled in system settings but disconnected > 30s).
         */
        fun isDisconnectedAlertActive(
            context: Context,
            nowElapsedMs: Long = SystemClock.elapsedRealtime()
        ): Boolean {
            if (!isEnabledInSettings(context)) return false
            if (isConnected) return false
            val disconnectStart = disconnectedSinceElapsedMs ?: return false
            return (nowElapsedMs - disconnectStart) >= DISCONNECT_ALERT_THRESHOLD_MS
        }

        @VisibleForTesting
        fun resetStateForTesting() {
            isConnected = false
            disconnectedSinceElapsedMs = null
            rebindAttempts = 0
            rebindRequester = null
            isEnabledInSettingsOverride = null
        }

        @VisibleForTesting
        fun simulateStateForTesting(
            connected: Boolean,
            disconnectedSince: Long? = null,
            attempts: Int = 0
        ) {
            isConnected = connected
            disconnectedSinceElapsedMs = disconnectedSince
            rebindAttempts = attempts
        }
    }
}
