package org.calmaphone.app.core.licensing

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import org.calmaphone.app.MainActivity
import org.calmaphone.app.R
import org.calmaphone.app.core.licensing.model.EntitlementState

enum class TrialExpiryLevel {
    NONE,
    THIRTY_DAYS,
    SEVEN_DAYS,
    ONE_DAY,
    EXPIRED
}

/**
 * MZ-03: Expiry warning logic for free trial.
 * Computed on app resume; drives caregiver notifications and Admin health banner.
 */
object TrialExpiryWarning {

    const val CHANNEL_ID = "caregiver_trial_alerts"
    const val NOTIFICATION_ID = 7001

    fun computeLevel(state: EntitlementState): TrialExpiryLevel {
        return when (state) {
            is EntitlementState.Trial -> {
                when {
                    state.remainingDays <= 1 -> TrialExpiryLevel.ONE_DAY
                    state.remainingDays <= 7 -> TrialExpiryLevel.SEVEN_DAYS
                    state.remainingDays <= 30 -> TrialExpiryLevel.THIRTY_DAYS
                    else -> TrialExpiryLevel.NONE
                }
            }
            is EntitlementState.Expired -> TrialExpiryLevel.EXPIRED
            is EntitlementState.Premium, EntitlementState.TrialNotStarted, EntitlementState.Unknown -> TrialExpiryLevel.NONE
        }
    }

    fun hasWarning(state: EntitlementState): Boolean = computeLevel(state) != TrialExpiryLevel.NONE

    /**
     * Checks trial status on app resume and updates/cancels the caregiver notification.
     */
    fun checkAndNotify(context: Context, state: EntitlementState) {
        val level = computeLevel(state)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        if (level == TrialExpiryLevel.NONE) {
            nm.cancel(NOTIFICATION_ID)
            return
        }

        ensureChannel(nm, context)

        val remainingDays = (state as? EntitlementState.Trial)?.remainingDays ?: 0
        val text = when (level) {
            TrialExpiryLevel.ONE_DAY -> context.getString(R.string.trial_warning_desc_1)
            TrialExpiryLevel.SEVEN_DAYS -> context.getString(R.string.trial_warning_desc_7, remainingDays)
            TrialExpiryLevel.THIRTY_DAYS -> context.getString(R.string.trial_warning_desc_30, remainingDays)
            TrialExpiryLevel.EXPIRED -> context.getString(R.string.trial_warning_desc_expired)
            TrialExpiryLevel.NONE -> return
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.trial_warning_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        nm.notify(NOTIFICATION_ID, notification)
    }

    private fun ensureChannel(nm: NotificationManager, context: Context) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.trial_warning_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = context.getString(R.string.trial_warning_channel_desc)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }
}
