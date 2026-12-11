package org.calmaphone.app.core.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.LocalAppPalette

enum class Button3DStyle {
    Primary,
    Success,
    Danger,
    Assistant,
    Surface,
    Warning
}

/**
 * Unified button component with senior motor tolerance:
 * - Polished, modern aesthetic aligning with Home screen theme.
 * - Flat surfaces with subtle rounded borders.
 * - Smooth interactive press feedback (alpha + scale).
 * - Drag-tolerant tap confirmation (seniorClickable).
 * - Debounce against tremors ([SENIOR_DEBOUNCE_MS], [debounceMillis] for keypad keys).
 * - Haptic feedback on press and activation.
 *
 * T-303: [height] is a MINIMUM, not a fixed height. A label that wraps to two lines (a long
 * translation, or the 1.30 font-scale cap) grows the button instead of being clipped by it. Labels
 * get a line height relative to their own font size ([Elevated3DButtonDefaults.labelTextStyle]),
 * so a wrapped 14sp label is not spaced like the theme's 20sp body text. A button that must match
 * its neighbours in a row is given `Modifier.fillMaxHeight()` inside a
 * `Row(Modifier.height(IntrinsicSize.Min))`, so the whole row grows evenly. Never fix the height
 * through [modifier]: that brings the clipping back.
 */
@Composable
fun Elevated3DButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    style: Button3DStyle = Button3DStyle.Primary,
    enabled: Boolean = true,
    soundFeedback: Boolean = true,
    debounceMillis: Long = SENIOR_DEBOUNCE_MS,
    height: Dp = 76.dp,
    shape: Shape = RoundedCornerShape(20.dp),
    content: @Composable RowScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isDark = LocalAppPalette.current.isDark

    val (backgroundColor, borderColor) = when (style) {
        Button3DStyle.Primary -> Pair(
            if (isDark) Color(0xFF2563EB) else Color(0xFF1D4ED8),
            if (isDark) Color(0x3360A5FA) else Color(0x221D4ED8)
        )
        Button3DStyle.Success -> Pair(
            if (isDark) Color(0xFF16A34A) else Color(0xFF15803D),
            if (isDark) Color(0x334ADE80) else Color(0x2215803D)
        )
        Button3DStyle.Danger -> Pair(
            if (isDark) Color(0xFFDC2626) else Color(0xFFB91C1C),
            if (isDark) Color(0x33F87171) else Color(0x22B91C1C)
        )
        Button3DStyle.Assistant -> Pair(
            if (isDark) Color(0xFF7C3AED) else Color(0xFF6D28D9),
            if (isDark) Color(0x33A78BFA) else Color(0x226D28D9)
        )
        Button3DStyle.Warning -> Pair(
            if (isDark) Color(0xFFD97706) else Color(0xFFB45309),
            if (isDark) Color(0x33FBBF24) else Color(0x22B45309)
        )
        Button3DStyle.Surface -> Pair(
            AppSurfaceVariant,
            if (isDark) Color(0x22FFFFFF) else Color(0x18000000)
        )
    }

    val pressAlpha by animateFloatAsState(
        targetValue = if (isPressed) 0.82f else 1f,
        animationSpec = tween(durationMillis = 60),
        label = "ButtonPressAlpha"
    )
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.985f else 1f,
        animationSpec = tween(durationMillis = 60),
        label = "ButtonPressScale"
    )

    Box(
        modifier = modifier
            .heightIn(min = height)
            .graphicsLayer {
                alpha = pressAlpha
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(shape)
            .background(backgroundColor)
            .border(1.dp, borderColor, shape)
            .seniorClickable(
                enabled = enabled,
                soundFeedback = soundFeedback,
                debounceMillis = debounceMillis,
                interactionSource = interactionSource,
                onLongClick = onLongClick,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(
            LocalContentColor provides contentColorFor3DStyle(style),
            LocalTextStyle provides LocalTextStyle.current.merge(Elevated3DButtonDefaults.labelTextStyle)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = Elevated3DButtonDefaults.HorizontalPadding,
                        vertical = Elevated3DButtonDefaults.VerticalPadding
                    ),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }
    }
}

/** T-303: the measurements [Elevated3DButton] lays its content out with. */
object Elevated3DButtonDefaults {

    /** Inset of the content from the button's sides. */
    val HorizontalPadding: Dp = 14.dp

    /**
     * Inset of the content from the top and bottom edges. It only matters once the content is
     * taller than the button's minimum height: single-line labels stay centred in that minimum.
     */
    val VerticalPadding: Dp = 6.dp

    /**
     * Line height of a label, relative to the label's own font size. The theme's `bodyLarge` (the
     * style a button inherits) fixes 26sp, which spaced a wrapped 13sp label like double-spaced
     * body text and pushed its second line out of the button.
     */
    val LabelLineHeight = 1.15.em

    /**
     * The text style merged into every label inside the button: centred, with [LabelLineHeight]
     * and the extra line spacing trimmed above the first line and below the last, so a label of
     * one line keeps its natural font height and the button its minimum height. A caller that
     * sets its own `lineHeight` on a label still wins over this one.
     */
    val labelTextStyle: TextStyle = TextStyle(
        textAlign = TextAlign.Center,
        lineHeight = LabelLineHeight,
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.Both
        )
    )
}
