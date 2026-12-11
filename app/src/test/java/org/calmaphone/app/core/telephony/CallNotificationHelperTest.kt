package org.calmaphone.app.core.telephony

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.R
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * T-214 (P-04): the full-screen, heads-up call notification is only for a call that rings
 * unseen. On Calma's own call screen, or once answered, it sat over the call status and timer.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CallNotificationHelperTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val nm = context.getSystemService(NotificationManager::class.java)

    @After
    fun tearDown() {
        CallNotificationHelper.hide(context)
        CallNotificationHelper.callScreenVisible = false
    }

    private fun posted() = shadowOf(nm).allNotifications.single()

    @Test
    fun `a ringing call nobody sees gets the full-screen notification`() {
        CallNotificationHelper.callScreenVisible = false
        CallNotificationHelper.show(context, ringing = true)

        val n = posted()
        assertThat(n.channelId).isEqualTo("active_call_channel")
        assertThat(n.fullScreenIntent).isNotNull()
        assertThat(shadowOf(n).contentTitle).isEqualTo(context.getString(R.string.notif_call_incoming))
    }

    @Test
    fun `a ringing call already on screen gets the quiet notification`() {
        CallNotificationHelper.callScreenVisible = true
        CallNotificationHelper.show(context, ringing = true)

        val n = posted()
        assertThat(n.channelId).isEqualTo("ongoing_call_channel")
        assertThat(n.fullScreenIntent).isNull()
        assertThat(shadowOf(n).contentTitle).isEqualTo(context.getString(R.string.notif_call_incoming))
    }

    @Test
    fun `an answered call drops to the quiet notification`() {
        CallNotificationHelper.show(context, ringing = true)
        CallNotificationHelper.show(context, ringing = false)

        val n = posted()
        assertThat(n.channelId).isEqualTo("ongoing_call_channel")
        assertThat(n.fullScreenIntent).isNull()
        assertThat(shadowOf(n).contentTitle).isEqualTo(context.getString(R.string.notif_call_in_progress))
    }

    @Test
    fun `the quiet channel cannot heads-up`() {
        CallNotificationHelper.show(context, ringing = false)
        assertThat(nm.getNotificationChannel("ongoing_call_channel").importance)
            .isEqualTo(NotificationManager.IMPORTANCE_LOW)
    }
}
