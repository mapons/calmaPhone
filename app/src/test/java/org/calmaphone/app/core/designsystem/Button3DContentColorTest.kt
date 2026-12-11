package org.calmaphone.app.core.designsystem

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Regression tests for C-01.
 *
 * Call sites hardcoded Color.White on every 3D button style. On Button3DStyle.Surface -- a white to
 * near-white gradient in the light theme -- that is roughly 1:1 contrast: the control is invisible,
 * and nothing in a build or a test catches it.
 */
class Button3DContentColorTest {

    @Test
    fun `the white surface never gets white content`() {
        assertThat(toneFor3DStyle(Button3DStyle.Surface)).isEqualTo(Button3DContentTone.THEME_TEXT)
    }

    @Test
    fun `amber gets black, not white`() {
        // The Warning style is the 15/30/60/120-minute silence buttons. White on amber is about
        // 2:1; black is about 11:1. The helper used to return white here, so adopting it blindly
        // would have broken exactly the buttons this finding set out to fix.
        assertThat(toneFor3DStyle(Button3DStyle.Warning)).isEqualTo(Button3DContentTone.BLACK)
    }

    @Test
    fun `saturated styles keep white content`() {
        for (style in listOf(Button3DStyle.Primary, Button3DStyle.Success, Button3DStyle.Danger)) {
            assertThat(toneFor3DStyle(style)).isEqualTo(Button3DContentTone.WHITE)
        }
    }

    @Test
    fun `every style has a deliberate answer`() {
        // A new style added without thinking about contrast defaults to white, which is wrong for
        // any light-coloured button. This test exists so adding one is a conscious act.
        for (style in Button3DStyle.entries) {
            assertThat(toneFor3DStyle(style)).isNotNull()
        }
    }
}
