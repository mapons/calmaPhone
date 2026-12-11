package org.calmaphone.app.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.core.theme.CalmaLauncherTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * T-303: [Elevated3DButton] grows with its content instead of clipping it.
 *
 * Everything renders inside the app theme at font scale 1.30, the cap `CalmaLauncherTheme`
 * allows, which is where two-line labels used to be cut.
 *
 * Text measurement: Robolectric's default LEGACY graphics mode lays text out with synthetic
 * metrics (a 13-character line measured 13px wide), so the two-line label test opts into
 * `@GraphicsMode(NATIVE)`, Robolectric's native graphics runtime, which measures with the real
 * Roboto font files. The other tests do not depend on text measurement: they use fixed-size
 * children or read the provided text style.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Elevated3DButtonLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Composable
    private fun AtMaxFontScale(content: @Composable () -> Unit) {
        val system = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(system.density, FONT_SCALE)) {
            CalmaLauncherTheme(content = content)
        }
    }

    private fun bounds(tag: String): DpRect =
        composeRule.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()

    private val DpRect.heightDp: Float
        get() = (bottom - top).value

    @Test
    fun contentTallerThanTheMinimum_growsTheButton_andStaysInside() {
        composeRule.setContent {
            AtMaxFontScale {
                Elevated3DButton(
                    onClick = {},
                    height = 56.dp,
                    modifier = Modifier
                        .width(240.dp)
                        .testTag(BUTTON)
                ) {
                    Box(
                        modifier = Modifier
                            .size(100.dp)
                            .testTag(CHILD)
                    )
                }
            }
        }

        val button = bounds(BUTTON)
        val child = bounds(CHILD)
        assertThat(button.heightDp).isAtLeast(100f)
        assertThat(child.top.value).isAtLeast(button.top.value)
        assertThat(child.bottom.value).isAtMost(button.bottom.value)
    }

    @Test
    fun contentShorterThanTheMinimum_keepsTheButtonAtItsHeight() {
        composeRule.setContent {
            AtMaxFontScale {
                Elevated3DButton(
                    onClick = {},
                    height = 56.dp,
                    modifier = Modifier
                        .width(240.dp)
                        .testTag(BUTTON)
                ) {
                    Box(modifier = Modifier.size(24.dp))
                }
            }
        }

        assertThat(bounds(BUTTON).heightDp).isWithin(0.5f).of(56f)
    }

    @Test
    fun buttonsInAnIntrinsicHeightRow_growTogether() {
        composeRule.setContent {
            AtMaxFontScale {
                Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                    Elevated3DButton(
                        onClick = {},
                        height = 56.dp,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag(BUTTON)
                    ) {
                        Box(modifier = Modifier.size(100.dp))
                    }
                    Elevated3DButton(
                        onClick = {},
                        height = 56.dp,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag(NEIGHBOUR)
                    ) {
                        Box(modifier = Modifier.size(24.dp))
                    }
                }
            }
        }

        val tall = bounds(BUTTON)
        val neighbour = bounds(NEIGHBOUR)
        assertThat(tall.heightDp).isAtLeast(100f)
        assertThat(neighbour.heightDp).isWithin(0.5f).of(tall.heightDp)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun twoLineLabel_isNotClipped_andIsCompactlySpaced() {
        var layout: TextLayoutResult? = null
        var densityPx = 0f
        composeRule.setContent {
            AtMaxFontScale {
                densityPx = LocalDensity.current.density
                Elevated3DButton(
                    onClick = {},
                    height = 56.dp,
                    modifier = Modifier
                        .width(280.dp)
                        .testTag(BUTTON)
                ) {
                    Text(
                        text = "ADD EMERGENCY\nCONTACT",
                        fontSize = LABEL_SP.sp,
                        onTextLayout = { layout = it },
                        modifier = Modifier.testTag(LABEL)
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val result = checkNotNull(layout)
        assertThat(result.lineCount).isEqualTo(2)
        assertThat(result.hasVisualOverflow).isFalse()

        // Baseline to baseline. With the theme's fixed 26sp body line height this was 26 x 1.30
        // = 33.8sp for a 15sp label, more than double its font size.
        val fontPx = LABEL_SP * FONT_SCALE * densityPx
        val lineSpacingPx = result.getLineBaseline(1) - result.getLineBaseline(0)
        assertThat(lineSpacingPx).isAtMost(fontPx * MAX_LINE_SPACING_RATIO)
        // A real measurement happened: two lines are taller than two font sizes.
        assertThat(result.size.height.toFloat()).isGreaterThan(fontPx * 2f)

        val button = bounds(BUTTON)
        val label = bounds(LABEL)
        assertThat(button.heightDp).isAtLeast(56f)
        assertThat(label.top.value).isAtLeast(button.top.value)
        assertThat(label.bottom.value).isAtMost(button.bottom.value)
    }

    @Test
    fun labelsInsideTheButton_getARelativeLineHeight() {
        var provided: TextStyle? = null
        composeRule.setContent {
            AtMaxFontScale {
                Elevated3DButton(onClick = {}, height = 56.dp) {
                    provided = LocalTextStyle.current
                    Text("OK")
                }
            }
        }
        composeRule.waitForIdle()

        val style = checkNotNull(provided)
        assertThat(style.lineHeight.isEm).isTrue()
        assertThat(style.lineHeight.value).isWithin(0.001f).of(1.15f)
        assertThat(style.lineHeightStyle).isEqualTo(
            LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)
        )
        assertThat(style.textAlign).isEqualTo(TextAlign.Center)
    }

    private companion object {
        const val FONT_SCALE = 1.30f
        const val LABEL_SP = 15f

        /** The task's bound: line spacing at most 1.2 x the scaled font size. */
        const val MAX_LINE_SPACING_RATIO = 1.2f

        const val BUTTON = "button"
        const val NEIGHBOUR = "neighbour"
        const val CHILD = "child"
        const val LABEL = "label"
    }
}
