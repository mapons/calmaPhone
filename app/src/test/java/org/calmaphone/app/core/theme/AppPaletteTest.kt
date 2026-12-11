package org.calmaphone.app.core.theme

import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * D-06: the senior surfaces react to the theme, and stay readable in both.
 *
 * The Home tiles, the notification feed and the status controls held their colours as private hex
 * literals in whichever file drew them, so they were identical in both themes. A caregiver
 * switching to the light theme got a light background with the dark theme's surfaces still on it
 * -- most visibly the feed card, a pale grey card that all but disappeared against the pale grey
 * ground it was supposed to stand out from.
 */
class AppPaletteTest {

    private fun channel(component: Float): Double {
        val c = component.toDouble()
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    /** WCAG relative luminance. */
    private fun luminance(color: Color): Double =
        0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)

    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private val palettes = listOf(DarkPalette, LightPalette)

    /** WCAG AA for large text. Every label on this phone is large text. */
    private val minimumContrast = 3.0

    @Test
    fun `tile labels are readable on the tile`() {
        palettes.forEach { palette ->
            assertThat(contrast(palette.onTileSurface, palette.tileSurface))
                .isGreaterThan(minimumContrast)
        }
    }

    @Test
    fun `feed text is readable on the feed card`() {
        palettes.forEach { palette ->
            assertThat(contrast(palette.onFeedSurface, palette.feedSurface))
                .isGreaterThan(minimumContrast)
            assertThat(contrast(palette.onFeedSurfaceVariant, palette.feedSurface))
                .isGreaterThan(minimumContrast)
        }
    }

    /**
     * The failure this row is really about: in the light theme the feed card kept the dark
     * theme's pale grey and sat on a pale grey background, so the card had no edge at all.
     *
     * How a card separates itself differs by theme, and the rule has to say so honestly. On black,
     * fill does it: a pale card is unmistakable. On a near-white ground no fill can -- every
     * available colour is within a ratio of about 1.1 -- so the card is separated by its lit edge
     * and its shadow, which is what light-theme cards do everywhere. What must never happen again
     * is the light theme having neither: the dark theme's fill and no edge of its own.
     */
    @Test
    fun `the feed card separates itself from the background, by fill or by edge`() {
        assertThat(contrast(DarkPalette.feedSurface, DarkPalette.background)).isGreaterThan(3.0)

        assertThat(LightPalette.feedSurface).isNotEqualTo(LightPalette.background)
        assertThat(LightPalette.bevelBorder.alpha).isGreaterThan(0f)
        assertThat(LightPalette.bevelShadow.alpha).isGreaterThan(0f)
    }

    /** The two themes must not hand the feed the same card. That was the bug. */
    @Test
    fun `the feed card is not the same in both themes`() {
        assertThat(LightPalette.feedSurface).isNotEqualTo(DarkPalette.feedSurface)
    }

    @Test
    fun `a tile is distinguishable from the background it sits on`() {
        palettes.forEach { palette ->
            assertThat(contrast(palette.tileSurface, palette.background)).isGreaterThan(1.5)
        }
    }

    /** An active status glyph must be distinguishable from an inactive one, in both themes. */
    @Test
    fun `active and inactive status glyphs differ`() {
        palettes.forEach { palette ->
            assertThat(palette.statusActive).isNotEqualTo(palette.statusInactive)
            assertThat(contrast(palette.statusActive, palette.background)).isGreaterThan(2.0)
        }
    }

    /**
     * The hairline is a lit edge, so it has to be lighter than the surface in the dark theme and
     * darker in the light one. A white hairline on a white card is not a hairline.
     */
    @Test
    fun `the bevel hairline is visible against its own theme`() {
        assertThat(DarkPalette.bevelBorder.red).isGreaterThan(0.5f)
        assertThat(LightPalette.bevelBorder.red).isLessThan(0.5f)
        assertThat(DarkPalette.bevelBorder.alpha).isGreaterThan(0f)
        assertThat(LightPalette.bevelBorder.alpha).isGreaterThan(0f)
    }

    @Test
    fun `the two palettes disagree about being dark`() {
        assertThat(DarkPalette.isDark).isTrue()
        assertThat(LightPalette.isDark).isFalse()
    }
}
