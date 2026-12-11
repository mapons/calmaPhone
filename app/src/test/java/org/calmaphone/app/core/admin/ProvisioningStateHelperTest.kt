package org.calmaphone.app.core.admin

import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProvisioningStateHelperTest {

    private lateinit var context: Context
    private var simulatedTimeMs = 1_000_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        ProvisioningStateHelper.resetForTesting()
        simulatedTimeMs = 1_000_000L
        ProvisioningStateHelper.clock = { simulatedTimeMs }
    }

    @After
    fun tearDown() {
        ProvisioningStateHelper.resetForTesting()
    }

    @Test
    fun isUserSetupComplete_whenSettingIsOne_returnsTrue() {
        Settings.Secure.putInt(context.contentResolver, "user_setup_complete", 1)

        assertThat(ProvisioningStateHelper.isUserSetupComplete(context)).isTrue()
        assertThat(ProvisioningStateHelper.isSetupIncompleteWarning(context)).isFalse()
    }

    @Test
    fun isUserSetupComplete_whenSettingIsZero_returnsFalse() {
        Settings.Secure.putInt(context.contentResolver, "user_setup_complete", 0)

        assertThat(ProvisioningStateHelper.isUserSetupComplete(context)).isFalse()
    }

    @Test
    fun isSetupIncompleteWarning_withinThreshold_returnsFalse() {
        Settings.Secure.putInt(context.contentResolver, "user_setup_complete", 0)

        // First observation at t = 1,000,000
        assertThat(ProvisioningStateHelper.isUserSetupComplete(context)).isFalse()
        assertThat(ProvisioningStateHelper.isSetupIncompleteWarning(context)).isFalse()

        // Advance 5 minutes (300,000 ms < 600,000 ms threshold)
        simulatedTimeMs += 300_000L
        assertThat(ProvisioningStateHelper.isSetupIncompleteWarning(context)).isFalse()
    }

    @Test
    fun isSetupIncompleteWarning_afterThreshold_returnsTrue() {
        Settings.Secure.putInt(context.contentResolver, "user_setup_complete", 0)

        // First observation
        ProvisioningStateHelper.isUserSetupComplete(context)

        // Advance 10 minutes + 1 ms (>= 600,000 ms threshold)
        simulatedTimeMs += ProvisioningStateHelper.SETUP_INCOMPLETE_THRESHOLD_MS + 1L

        assertThat(ProvisioningStateHelper.isSetupIncompleteWarning(context)).isTrue()
    }

    @Test
    fun isSetupIncompleteWarning_clearsWhenSetupCompletes() {
        Settings.Secure.putInt(context.contentResolver, "user_setup_complete", 0)
        ProvisioningStateHelper.isUserSetupComplete(context)

        simulatedTimeMs += ProvisioningStateHelper.SETUP_INCOMPLETE_THRESHOLD_MS + 1L
        assertThat(ProvisioningStateHelper.isSetupIncompleteWarning(context)).isTrue()

        // Setup wizard completes
        Settings.Secure.putInt(context.contentResolver, "user_setup_complete", 1)
        assertThat(ProvisioningStateHelper.isSetupIncompleteWarning(context)).isFalse()
    }
}
