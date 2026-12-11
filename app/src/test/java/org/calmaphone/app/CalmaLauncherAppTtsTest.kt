package org.calmaphone.app

import android.content.Context
import android.media.AudioManager
import android.os.Looper
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.policy.Distribution
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.dataStore
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech

/**
 * B-13 (6ac5f6e7) made `triggerIncomingMessageAlert` read a message aloud whenever
 * TTS_AUTO_READ is on. T-302 switched text-to-speech off for the whole build
 * ([org.calmaphone.app.core.policy.Distribution.TTS_ENABLED] is false), and TTS_AUTO_READ is
 * remote-editable, so a stored or imported `true` must still produce silence: nothing spoken,
 * no engine bound and no [org.calmaphone.app.core.tts.SeniorTtsManager] built by the container.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalmaLauncherAppTtsTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val app: CalmaLauncherApp
        get() = context as CalmaLauncherApp

    @Before
    fun setUp() {
        runBlocking {
            context.dataStore.edit { it.clear() }
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
            app.updateCallState(null, org.calmaphone.app.core.telephony.CallStateArbiter.Source.RECEIVER)
        }
    }

    @After
    fun tearDown() {
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** Whether the container has built its lazy text-to-speech manager. */
    private fun ttsManagerWasBuilt(): Boolean {
        val container = app.container
        val field = container.javaClass.getDeclaredField("ttsManager\$delegate")
        field.isAccessible = true
        return (field.get(container) as Lazy<*>).isInitialized()
    }

    /** Gives the (would-be) background read-aloud coroutine, including its 1.5s delay, time to run. */
    private fun waitForWouldBeSpeech(timeoutMs: Long = 2_500) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
            Thread.sleep(50)
        }
    }

    @Test
    fun t302_ttsAutoReadEnabledButTtsOff_staysSilentAndBuildsNoEngine() = runBlocking {
        assertThat(Distribution.TTS_ENABLED).isFalse()
        context.dataStore.edit { SettingsCatalog.TTS_AUTO_READ.write(it, true) }

        app.triggerIncomingMessageAlert(
            IncomingMessageAlert(
                senderName = "Mom",
                senderNumber = "555123456",
                messageBody = "Call me when you can, sweetheart"
            )
        )
        waitForWouldBeSpeech()

        assertThat(ShadowTextToSpeech.getLastTextToSpeechInstance()).isNull()
        assertThat(ttsManagerWasBuilt()).isFalse()
    }

    @Test
    fun b13_ttsAutoReadDisabled_staysSilent() = runBlocking {
        context.dataStore.edit { SettingsCatalog.TTS_AUTO_READ.write(it, false) }

        app.triggerIncomingMessageAlert(
            IncomingMessageAlert(
                senderName = "Dad",
                senderNumber = "555987654",
                messageBody = "This must never be read aloud"
            )
        )
        waitForWouldBeSpeech()

        assertThat(ShadowTextToSpeech.getLastTextToSpeechInstance()).isNull()
    }
}
