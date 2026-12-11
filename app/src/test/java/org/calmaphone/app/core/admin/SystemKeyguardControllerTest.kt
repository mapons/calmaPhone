package org.calmaphone.app.core.admin

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.contracts.IDevicePolicyController
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowKeyguardManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SystemKeyguardControllerTest {

    private lateinit var context: Context
    private lateinit var keyguardManager: KeyguardManager
    private lateinit var shadowKm: ShadowKeyguardManager
    private lateinit var activity: Activity
    private val dpmController: IDevicePolicyController = mockk(relaxed = true)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        keyguardManager = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        shadowKm = shadowOf(keyguardManager)
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    }

    @Test
    fun whenDeviceOwner_requestDismissKeyguard_succeedsImmediately() {
        every { dpmController.isDeviceOwner() } returns true
        shadowKm.setKeyguardLocked(true)

        val controller = SystemKeyguardController(context, dpmController)
        var succeeded = false

        controller.requestDismissKeyguard(
            activity = activity,
            onDismissSucceeded = { succeeded = true }
        )

        assertThat(succeeded).isTrue()
    }

    @Test
    fun whenKeyguardNotLocked_requestDismissKeyguard_succeedsImmediately() {
        every { dpmController.isDeviceOwner() } returns false
        shadowKm.setKeyguardLocked(false)

        val controller = SystemKeyguardController(context, dpmController)
        var succeeded = false

        controller.requestDismissKeyguard(
            activity = activity,
            onDismissSucceeded = { succeeded = true }
        )

        assertThat(succeeded).isTrue()
    }

    @Test
    fun properties_reflectKeyguardManagerStatus() {
        every { dpmController.isDeviceOwner() } returns false
        shadowKm.setKeyguardLocked(true)
        shadowKm.setIsDeviceSecure(true)

        val controller = SystemKeyguardController(context, dpmController)

        assertThat(controller.isKeyguardLocked).isTrue()
        assertThat(controller.isDeviceSecure).isTrue()
    }
}
