package org.calmaphone.app.core.designsystem

import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A-01: CONFIRM and REJECT arrived in API 30. performHapticFeedback does not throw for an unknown
 * constant, it returns false and does nothing, so Android 6-10 got no tactile feedback at all --
 * silently, on the hardware this product is aimed at.
 */
@RunWith(RobolectricTestRunner::class)
class SeniorHapticsTest {

    private class RecordingView(context: Context) : View(context) {
        val performed = mutableListOf<Pair<Int, Int>>()
        override fun performHapticFeedback(feedbackConstant: Int, flags: Int): Boolean {
            performed += feedbackConstant to flags
            return true
        }
        override fun performHapticFeedback(feedbackConstant: Int): Boolean {
            return performHapticFeedback(feedbackConstant, 0)
        }
    }

    private fun record(block: (View) -> Unit): Pair<Int, Int> {
        val view = RecordingView(ApplicationProvider.getApplicationContext())
        block(view)
        return view.performed.single()
    }

    @Test
    @Config(sdk = [23])
    fun onMarshmallowTheConstantsExistSinceApi23() {
        val (confirmConstant, confirmFlags) = record { SeniorHaptics.confirm(it) }
        assertThat(confirmConstant).isEqualTo(HapticFeedbackConstants.VIRTUAL_KEY)
        assertThat(confirmFlags).isEqualTo(HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)

        val (rejectConstant, rejectFlags) = record { SeniorHaptics.reject(it) }
        assertThat(rejectConstant).isEqualTo(HapticFeedbackConstants.LONG_PRESS)
        assertThat(rejectFlags).isEqualTo(HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)

        val (tapConstant, tapFlags) = record { SeniorHaptics.tap(it) }
        assertThat(tapConstant).isEqualTo(HapticFeedbackConstants.KEYBOARD_TAP)
        assertThat(tapFlags).isEqualTo(HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)
    }

    @Test
    @Config(sdk = [29])
    fun onAndroid10TheApi30ConstantsAreStillAvoided() {
        val (confirmConstant, confirmFlags) = record { SeniorHaptics.confirm(it) }
        assertThat(confirmConstant).isEqualTo(HapticFeedbackConstants.VIRTUAL_KEY)
        assertThat(confirmFlags).isEqualTo(HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)

        val (rejectConstant, rejectFlags) = record { SeniorHaptics.reject(it) }
        assertThat(rejectConstant).isEqualTo(HapticFeedbackConstants.LONG_PRESS)
        assertThat(rejectFlags).isEqualTo(HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)
    }

    @Test
    @Config(sdk = [30])
    fun fromApi30TheExpressiveConstantsAreUsed() {
        val (confirmConstant, confirmFlags) = record { SeniorHaptics.confirm(it) }
        assertThat(confirmConstant).isEqualTo(HapticFeedbackConstants.CONFIRM)
        assertThat(confirmFlags).isEqualTo(HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)

        val (rejectConstant, rejectFlags) = record { SeniorHaptics.reject(it) }
        assertThat(rejectConstant).isEqualTo(HapticFeedbackConstants.REJECT)
        assertThat(rejectFlags).isEqualTo(HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)
    }

    @Test
    @Config(sdk = [34])
    fun onCurrentAndroidTheExpressiveConstantsAreUsed() {
        val (confirmConstant, confirmFlags) = record { SeniorHaptics.confirm(it) }
        assertThat(confirmConstant).isEqualTo(HapticFeedbackConstants.CONFIRM)
        assertThat(confirmFlags).isEqualTo(HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)

        val (rejectConstant, rejectFlags) = record { SeniorHaptics.reject(it) }
        assertThat(rejectConstant).isEqualTo(HapticFeedbackConstants.REJECT)
        assertThat(rejectFlags).isEqualTo(HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)
    }
}
