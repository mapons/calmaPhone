package org.calmaphone.app

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.licensing.TrialExpiryWarning
import org.calmaphone.app.core.licensing.model.EntitlementState
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** T-301: the resume-time trial warning runs only in a build that sells Premium. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainActivityTrialWarningTest {

    private lateinit var context: Application
    private lateinit var notificationManager: NotificationManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancelAll()
    }

    private fun trialNotificationPosted(): Boolean =
        shadowOf(notificationManager).getNotification(TrialExpiryWarning.NOTIFICATION_ID) != null

    @Test
    fun premiumOff_noCheckAndNoNotification_evenForAnExpiredState() {
        val ran = MainActivity.checkTrialExpiryOnResume(context, EntitlementState.Expired, premiumEnabled = false)

        assertThat(ran).isFalse()
        assertThat(trialNotificationPosted()).isFalse()
        assertThat(notificationManager.getNotificationChannel(TrialExpiryWarning.CHANNEL_ID)).isNull()
    }

    @Test
    fun premiumOn_anExpiredTrialNotifiesTheCaregiver() {
        val ran = MainActivity.checkTrialExpiryOnResume(context, EntitlementState.Expired, premiumEnabled = true)

        assertThat(ran).isTrue()
        assertThat(trialNotificationPosted()).isTrue()
    }

    @Test
    fun premiumOn_noWarningBeforeTheTrialStarts() {
        val ran = MainActivity.checkTrialExpiryOnResume(context, EntitlementState.TrialNotStarted, premiumEnabled = true)

        assertThat(ran).isTrue()
        assertThat(trialNotificationPosted()).isFalse()
    }
}
