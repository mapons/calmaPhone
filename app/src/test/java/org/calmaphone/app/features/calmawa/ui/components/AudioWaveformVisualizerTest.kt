package org.calmaphone.app.features.calmawa.ui.components

import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AudioWaveformVisualizerTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun rendersWithEmptyAmplitudes_doesNotCrash() {
        composeRule.setContent {
            AudioWaveformVisualizer(amplitudes = emptyList())
        }
    }

    @Test
    fun rendersWithAmplitudes_doesNotCrash() {
        composeRule.setContent {
            AudioWaveformVisualizer(
                amplitudes = listOf(0.1f, 0.5f, 0.8f, 0.3f, 0.9f, 0.2f)
            )
        }
    }

    @Test
    fun rendersWithOverMaxBarsAmplitudes_doesNotCrash() {
        composeRule.setContent {
            AudioWaveformVisualizer(
                amplitudes = List(100) { it / 100f }
            )
        }
    }
}
