package org.calmaphone.app.core.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * The battery and signal glyphs, drawn once (D-05).
 *
 * There were two of each: a Canvas pair private to `HomeStatusBar` and a layout-built pair here,
 * used by the lock screen. They were not accidental copies of one another -- they drew different
 * shapes at different fixed sizes -- so the two surfaces that show the same three facts about the
 * phone showed them differently, and a change to one never reached the other.
 *
 * The Canvas versions won: they scale to whatever size the caller gives them, and they take their
 * colours from the caller rather than hardcoding a palette, which is what let the status bar move
 * onto the theme tokens in D-06.
 */
@Composable
fun CellularSignalBars(
    hasCoverage: Boolean,
    level: Int, // 0..4
    activeColor: Color,
    inactiveColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val totalBars = 4
        val spacing = size.width * 0.12f
        val barWidth = (size.width - spacing * (totalBars - 1)) / totalBars
        val fillActiveColor = if (hasCoverage) activeColor else inactiveColor

        for (i in 0 until totalBars) {
            val barHeightFraction = (i + 1).toFloat() / totalBars.toFloat()
            val barHeight = size.height * barHeightFraction
            val x = i * (barWidth + spacing)
            val y = size.height - barHeight

            val isBarFilled = hasCoverage && (i < level || level == 0 && i == 0)
            val barColor = if (isBarFilled) fillActiveColor else inactiveColor.copy(alpha = 0.35f)

            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, y),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(2f, 2f)
            )
        }
    }
}

@Composable
fun BatteryIndicatorIcon(
    percentage: Int,
    isCharging: Boolean,
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val strokeWidth = 2.dp.toPx()
        val capWidth = 3.dp.toPx()
        val bodyWidth = size.width - capWidth - 2f
        val bodyHeight = size.height
        val corner = 3.dp.toPx()

        // Battery outer border
        drawRoundRect(
            color = color,
            topLeft = Offset(0f, 0f),
            size = Size(bodyWidth, bodyHeight),
            cornerRadius = CornerRadius(corner, corner),
            style = Stroke(width = strokeWidth)
        )

        // Positive battery terminal cap
        drawRoundRect(
            color = color,
            topLeft = Offset(bodyWidth + 2f, bodyHeight * 0.25f),
            size = Size(capWidth, bodyHeight * 0.5f),
            cornerRadius = CornerRadius(1.5f, 1.5f)
        )

        // Inner fill
        val clampedPct = percentage.coerceIn(0, 100) / 100f
        val fillPadding = strokeWidth + 1f
        val fillWidth = (bodyWidth - fillPadding * 2) * clampedPct
        val fillHeight = bodyHeight - fillPadding * 2

        if (fillWidth > 0f) {
            drawRoundRect(
                color = color,
                topLeft = Offset(fillPadding, fillPadding),
                size = Size(fillWidth, fillHeight),
                cornerRadius = CornerRadius(corner / 2, corner / 2)
            )
        }
    }
}
