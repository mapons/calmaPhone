package org.calmaphone.app.core.designsystem

import android.content.Context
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
class SeniorSoundPlayerTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        SeniorSoundPlayer.resetForTesting(enabled = true, callActive = false)
    }

    @After
    fun tearDown() {
        SeniorSoundPlayer.resetForTesting(enabled = true, callActive = false)
    }

    @Test
    fun playClick_whenEnabledAndNoCall_requestsSound() {
        SeniorSoundPlayer.isEnabled = true
        SeniorSoundPlayer.isCallActive = false

        SeniorSoundPlayer.playClick()

        assertThat(SeniorSoundPlayer.playCountForTesting).isEqualTo(1)
    }

    @Test
    fun playClick_whenDisabled_doesNotRequestSound() {
        SeniorSoundPlayer.isEnabled = false
        SeniorSoundPlayer.isCallActive = false

        SeniorSoundPlayer.playClick()

        assertThat(SeniorSoundPlayer.playCountForTesting).isEqualTo(0)
    }

    @Test
    fun playClick_whenCallActive_doesNotRequestSound() {
        SeniorSoundPlayer.isEnabled = true
        SeniorSoundPlayer.isCallActive = true

        SeniorSoundPlayer.playClick()

        assertThat(SeniorSoundPlayer.playCountForTesting).isEqualTo(0)
    }

    @Test
    fun init_isIdempotentAndSafe() {
        SeniorSoundPlayer.init(context)
        SeniorSoundPlayer.init(context)
        // Should not throw or crash
        assertThat(SeniorSoundPlayer.isEnabled).isTrue()
    }
}
