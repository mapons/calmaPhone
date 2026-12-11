package org.calmaphone.app.core.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.core.theme.Radius
import org.calmaphone.app.core.theme.Spacing
import org.calmaphone.app.core.theme.TextSize

/**
 * A tile on the Home grid: an icon over a label, the whole tile being the target (D-07).
 *
 * The Home tiles were the one surface not on the design system. They were plain
 * `clickable(indication = null)` boxes -- no press feedback, no haptics, no debounce, no
 * accessibility role -- on the screen the senior touches most (L-01). Everything the design system
 * offers stopped at the edge of this grid: the drag tolerance of `seniorClickable`, the 300 ms
 * debounce that absorbs a tremor, the haptic tick that confirms the press landed.
 *
 * [holdMillis] turns the tile into a sustained-press gate, which is what the SOS tile needs: an
 * emergency call must not be one brush of a sleeve away.
 *
 * This overload takes the icon as a slot, so a tile can show an installed app's own icon rather
 * than a vector.
 */
@Composable
fun SeniorTile(
    label: String,
    onClick: () -> Unit,
    tileHeight: Dp,
    background: Color,
    labelColor: Color,
    modifier: Modifier = Modifier,
    labelSize: TextUnit = TextSize.label,
    labelMaxLines: Int = 1,
    cornerRadius: Dp = Radius.sheet,
    holdMillis: Long? = null,
    /** Shown when a [holdMillis] tile is released too early; defaults to "hold to open". */
    holdHint: String? = null,
    badge: @Composable (BoxScope.() -> Unit)? = null,
    icon: @Composable () -> Unit
) {
    var holdProgress by remember { mutableFloatStateOf(0f) }

    // T-213 follow-up (owner, 2026-10-09): the grid tiles confirmed a press only by haptic and
    // sound; nothing moved on screen, which on the most-touched surface reads as a dead button.
    // Same press language as Elevated3DButton -- sink and dim -- tuned up a little because these
    // surfaces are far larger than a button.
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressedVisual = isPressed || holdProgress > 0f
    val pressAlpha by animateFloatAsState(
        targetValue = if (pressedVisual) 0.78f else 1f,
        animationSpec = tween(durationMillis = 90),
        label = "tilePressAlpha"
    )
    val pressScale by animateFloatAsState(
        targetValue = if (pressedVisual) 0.95f else 1f,
        animationSpec = tween(durationMillis = 90),
        label = "tilePressScale"
    )

    val base = modifier
        .height(tileHeight)
        .graphicsLayer {
            alpha = pressAlpha
            scaleX = pressScale
            scaleY = pressScale
        }
        .clip(RoundedCornerShape(cornerRadius))
        .background(background)

    val interactive = if (holdMillis != null) {
        base.longPressGate(
            holdMillis = holdMillis,
            hintText = holdHint,
            onProgress = { holdProgress = it },
            onActivated = onClick
        )
    } else {
        base.seniorClickable(interactionSource = interactionSource, onClick = onClick)
    }

    Box(
        modifier = interactive.padding(Spacing.sm),
        contentAlignment = Alignment.Center
    ) {
        // T-203: Linear fill animation during sustained hold
        if (holdProgress > 0f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(cornerRadius))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.15f),
                                Color.White.copy(alpha = 0.40f)
                            )
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .align(Alignment.BottomCenter)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.Black.copy(alpha = 0.2f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(holdProgress.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .background(Color.White)
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(contentAlignment = Alignment.Center) {
                // T-203: Radial fill ring around icon during hold
                if (holdProgress > 0f) {
                    CircularProgressIndicator(
                        progress = { holdProgress.coerceIn(0f, 1f) },
                        modifier = Modifier.size(60.dp),
                        color = Color.White,
                        strokeWidth = 3.dp,
                        trackColor = Color.White.copy(alpha = 0.2f)
                    )
                }
                icon()
            }

            Spacer(modifier = Modifier.height(6.dp))

            var scaledFontSize by remember(label, labelSize) {
                mutableStateOf(labelSize)
            }

            Text(
                text = label,
                color = labelColor,
                fontSize = scaledFontSize,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = labelMaxLines,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { textLayoutResult ->
                    if (textLayoutResult.hasVisualOverflow && scaledFontSize.value > TextSize.MINIMUM_SENIOR.value) {
                        scaledFontSize = (scaledFontSize.value - 1f).coerceAtLeast(TextSize.MINIMUM_SENIOR.value).sp
                    }
                }
            )
        }

        if (badge != null) badge()
    }
}

/** The common case: a vector icon inside a coloured circle. */
@Composable
fun SeniorTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    tileHeight: Dp,
    background: Color,
    iconTint: Color,
    iconBackground: Color,
    labelColor: Color,
    circleSize: Dp,
    iconSize: Dp,
    modifier: Modifier = Modifier,
    labelSize: TextUnit = TextSize.label,
    labelMaxLines: Int = 1,
    cornerRadius: Dp = Radius.sheet,
    holdMillis: Long? = null,
    /** Shown when a [holdMillis] tile is released too early; defaults to "hold to open". */
    holdHint: String? = null,
    badge: @Composable (BoxScope.() -> Unit)? = null
) {
    SeniorTile(
        label = label,
        onClick = onClick,
        tileHeight = tileHeight,
        background = background,
        labelColor = labelColor,
        modifier = modifier,
        labelSize = labelSize,
        labelMaxLines = labelMaxLines,
        cornerRadius = cornerRadius,
        holdMillis = holdMillis,
        holdHint = holdHint,
        badge = badge
    ) {
        Box(
            modifier = Modifier
                .size(circleSize)
                .clip(CircleShape)
                .background(iconBackground),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                // The label sits directly below and carries the meaning; a duplicate
                // announcement is noise for a TalkBack user (X-11).
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}
