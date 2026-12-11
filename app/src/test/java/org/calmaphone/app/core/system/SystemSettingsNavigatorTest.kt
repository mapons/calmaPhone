package org.calmaphone.app.core.system

import android.app.Application
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SystemSettingsNavigatorTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun `the app's own notification listener is resolved from the manifest`() {
        val listener = SystemSettingsNavigator.ownNotificationListener(app)
        assertThat(listener?.packageName).isEqualTo(app.packageName)
        assertThat(listener?.className).endsWith(".CalmaWaNotificationService")
    }

    /** T-214 (P-12): straight to Calma's own switch instead of the list of every listener. */
    @Test
    fun `notification access opens the app's own detail page`() {
        assertThat(SystemSettingsNavigator.openNotificationAccess(app)).isTrue()

        val started = shadowOf(app).nextStartedActivity
        assertThat(started.action).isEqualTo(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
        assertThat(started.getStringExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME))
            .isEqualTo(SystemSettingsNavigator.ownNotificationListener(app)!!.flattenToString())
    }
}
