package org.calmaphone.app.core.system

import android.app.Activity
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LockScreenWindowFlagsControllerTest {

    @Test
    fun updateFlags_executesWithoutCrash() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val controller = LockScreenWindowFlagsController()

        controller.updateFlags(activity, true)
        controller.updateFlags(activity, false)

        assertThat(activity.isFinishing).isFalse()
    }
}
