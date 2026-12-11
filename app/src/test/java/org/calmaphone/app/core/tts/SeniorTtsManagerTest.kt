package org.calmaphone.app.core.tts

import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech

/**
 * T-302: with text-to-speech disabled the manager must never create the platform engine, must
 * never speak, and must still honour the X-09 contract (the done callback always fires).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SeniorTtsManagerTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun disabled_neverCreatesTheEngine() {
        val manager = SeniorTtsManager(context, enabled = false)

        assertThat(ShadowTextToSpeech.getLastTextToSpeechInstance()).isNull()
        assertThat(manager.isSpeaking).isFalse()
    }

    @Test
    fun disabled_speakInvokesOnDoneImmediatelyAndSpeaksNothing() {
        val manager = SeniorTtsManager(context, enabled = false)
        var done = 0

        manager.speak("Hello") { done++ }

        assertThat(done).isEqualTo(1)
        assertThat(ShadowTextToSpeech.getLastTextToSpeechInstance()).isNull()
        assertThat(manager.isSpeaking).isFalse()
    }

    @Test
    fun disabled_speakAlertInvokesOnDoneImmediately() {
        val manager = SeniorTtsManager(context, enabled = false)
        var done = 0

        manager.speakAlert("Mom", "Call me") { done++ }

        assertThat(done).isEqualTo(1)
        assertThat(ShadowTextToSpeech.getLastTextToSpeechInstance()).isNull()
    }

    @Test
    fun disabled_speakWithoutCallbackIsHarmless() {
        val manager = SeniorTtsManager(context, enabled = false)

        manager.speak("Hello")
        manager.speakAlert("Mom", "Call me")
        manager.stop()
        manager.shutdown()

        assertThat(ShadowTextToSpeech.getLastTextToSpeechInstance()).isNull()
    }

    @Test
    fun enabled_createsTheEngineAndDelegatesSpeech() {
        val manager = SeniorTtsManager(context, enabled = true)
        val engine = ShadowTextToSpeech.getLastTextToSpeechInstance()
        assertThat(engine).isNotNull()

        val shadow = shadowOf(engine)
        shadow.onInitListener?.onInit(TextToSpeech.SUCCESS)
        manager.speak("Hello senior")

        assertThat(shadow.lastSpokenText).isEqualTo("Hello senior")
    }
}
