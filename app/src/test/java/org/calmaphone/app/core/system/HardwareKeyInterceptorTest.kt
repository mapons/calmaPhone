package org.calmaphone.app.core.system

import android.content.ComponentName
import android.content.Context
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.admin.PinSecurityManager
import org.calmaphone.app.core.audio.VolumeLockManager
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HardwareKeyInterceptorTest {

    private lateinit var context: Context
    private lateinit var volumeLockManager: VolumeLockManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val admin = ComponentName(context, "FakeAdmin")
        val pin = PinSecurityManager(context)
        volumeLockManager = VolumeLockManager(context, admin, pin)
    }

    @Test
    fun whenProviderReturnsNull_returnsFalse() {
        val interceptor = HardwareKeyInterceptor { null }
        val event = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_DOWN)
        assertThat(interceptor.dispatchKeyEvent(event)).isFalse()
    }

    @Test
    fun whenLockInactive_returnsFalse() {
        val interceptor = HardwareKeyInterceptor { volumeLockManager }
        volumeLockManager.isLockActive = false
        val event = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_DOWN)
        assertThat(interceptor.dispatchKeyEvent(event)).isFalse()
    }

    @Test
    fun whenLockActive_andVolumeDown_consumesEvent() {
        val interceptor = HardwareKeyInterceptor { volumeLockManager }
        volumeLockManager.isLockActive = true
        val event = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_DOWN)
        assertThat(interceptor.dispatchKeyEvent(event)).isTrue()
    }

    @Test
    fun whenLockActive_andNonVolumeKey_returnsFalse() {
        val interceptor = HardwareKeyInterceptor { volumeLockManager }
        volumeLockManager.isLockActive = true
        val event = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)
        assertThat(interceptor.dispatchKeyEvent(event)).isFalse()
    }

    @Test
    fun duringACall_volumeKeysReachTheSystem() {
        val interceptor = HardwareKeyInterceptor(isCallInProgress = { true }) { volumeLockManager }
        volumeLockManager.isLockActive = true
        val event = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP)
        assertThat(interceptor.dispatchKeyEvent(event)).isFalse()
    }
}
