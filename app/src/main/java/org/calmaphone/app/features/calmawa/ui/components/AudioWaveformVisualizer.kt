package org.calmaphone.app.features.calmawa.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.calmaphone.app.core.theme.SuccessGreen

@Composable
fun AudioWaveformVisualizer(
    amplitudes: List<Float>,
    modifier: Modifier = Modifier,
    waveColor: Color = SuccessGreen,
    inactiveColor: Color = Color(0x3325D366)
) {
    val barWidth = 6.dp
    val barGap = 4.dp

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
    ) {
        val widthPx = size.width
        val heightPx = size.height
        val barWidthPx = barWidth.toPx()
        val barGapPx = barGap.toPx()
        val totalBarWidthPx = barWidthPx + barGapPx

        val maxBars = (widthPx / totalBarWidthPx).toInt().coerceAtLeast(1)
        val recentAmplitudes = if (amplitudes.size > maxBars) {
            amplitudes.takeLast(maxBars)
        } else {
            List(maxBars - amplitudes.size) { 0.05f } + amplitudes
        }

        recentAmplitudes.forEachIndexed { index, amp ->
            val barHeight = (heightPx * amp.coerceIn(0.08f, 1.0f)).coerceAtLeast(6f)
            val left = index * totalBarWidthPx
            val top = (heightPx - barHeight) / 2f

            val color = if (amp > 0.08f) waveColor else inactiveColor

            drawRoundRect(
                color = color,
                topLeft = Offset(left, top),
                size = Size(barWidthPx, barHeight),
                cornerRadius = CornerRadius(barWidthPx / 2f, barWidthPx / 2f)
            )
        }
    }
}
