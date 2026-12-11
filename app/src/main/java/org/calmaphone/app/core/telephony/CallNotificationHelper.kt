package org.calmaphone.app.core.telephony

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import androidx.core.app.NotificationCompat
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import org.calmaphone.app.MainActivity
import org.calmaphone.app.R

/**
 * In-call notification helper.
 *
 * A ringing call that nobody can see yet gets the full-screen notification, so the call screen
 * shows even when the screen is locked or another app is in front. Everything else -- a call
 * already on screen, an answered or outgoing call -- gets a quiet ongoing entry that only offers
 * a way back to the call.
 *
 * T-214 (P-04): the full-screen, high-importance notification used to stay up for the whole
 * call, and Android kept it as a heads-up banner over Calma's own call screen, hiding the call
 * status and timer; while ringing it already said "call in progress".
 */
object CallNotificationHelper {

    /** Urgent: full-screen intent for a ringing call. Id kept for devices that already have it. */
    private const val CHANNEL_ID = "active_call_channel"

    /** Quiet: no sound, no heads-up; a channel's importance cannot change once created. */
    private const val ONGOING_CHANNEL_ID = "ongoing_call_channel"

    private const val NOTIFICATION_ID = 6001

    /**
     * Whether MainActivity is resumed, so Calma's call screen is what the person sees. Kept by
     * MainActivity.onResume / onPause.
     */
    @Volatile
    var callScreenVisible: Boolean = false

    /** Whether the notification on screen is the urgent one; null when none is posted. */
    @Volatile
    private var postedUrgent: Boolean? = null

    /** The urgent full-screen notification is only for a call that rings unseen. */
    fun isUrgent(ringing: Boolean, callScreenVisible: Boolean): Boolean = ringing && !callScreenVisible

    fun show(context: Context, ringing: Boolean) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            createChannels(nm, context)

            val urgent = isUrgent(ringing, callScreenVisible)
            // A heads-up is not withdrawn by an update to a quieter notification on some
            // releases, so a change of kind replaces the notification instead of updating it.
            if (postedUrgent != null && postedUrgent != urgent) nm.cancel(NOTIFICATION_ID)

            val returnIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val builder = NotificationCompat.Builder(context, if (urgent) CHANNEL_ID else ONGOING_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_call)
                .setContentTitle(
                    context.getString(if (ringing) R.string.notif_call_incoming else R.string.notif_call_in_progress)
                )
                .setContentText(context.getString(R.string.notif_tap_to_return_call))
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setOngoing(true)
                .setContentIntent(returnIntent)
            if (urgent) {
                builder.setFullScreenIntent(returnIntent, true)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
            } else {
                builder.setPriority(NotificationCompat.PRIORITY_LOW)
                    .setSilent(true)
                    .setOnlyAlertOnce(true)
            }

            nm.notify(NOTIFICATION_ID, builder.build())
            postedUrgent = urgent
        } catch (e: Exception) {
            Log.e(TAG, "Failed to show call notification", e)
        }
    }

    fun hide(context: Context) {
        try {
            (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .cancel(NOTIFICATION_ID)
            postedUrgent = null
        } catch (e: Exception) {
            Log.w(TAG, "Failed to hide call notification", e)
        }
    }

    private fun createChannels(nm: NotificationManager, context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notif_channel_active_call),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = context.getString(R.string.notif_channel_active_call_desc)
                    setShowBadge(false)
                }
            )
            nm.createNotificationChannel(
                NotificationChannel(
                    ONGOING_CHANNEL_ID,
                    context.getString(R.string.notif_channel_ongoing_call),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.notif_channel_ongoing_call_desc)
                    setShowBadge(false)
                }
            )
        }
    }

    private const val TAG = "CallNotificationHelper"
}
