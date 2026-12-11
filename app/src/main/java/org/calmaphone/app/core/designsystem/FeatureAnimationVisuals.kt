package org.calmaphone.app.core.designsystem

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import org.calmaphone.app.core.theme.DangerRed
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.WarningAmber

/**
 * Renders the corresponding visual animation based on feature animation asset identifier.
 */
@Composable
fun FeatureVisualAnimation(
    animationAssetId: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF1E2638), Color(0xFF0D1117)),
                    radius = 400f
                )
            )
            .border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(24.dp)),
        contentAlignment = Alignment.Center
    ) {
        when (animationAssetId) {
            "anim_sound_prohibited" -> SoundControlVisual()
            "anim_phone_call" -> CustomCallVisual()
            "anim_sms_chat" -> CustomSmsVisual()
            "anim_camera_shutter" -> CustomCameraVisual()
            "anim_pinned_shield" -> PinnedModeVisual()
            else -> GenericFeatureVisual()
        }
    }
}

/**
 * Sound Control Animation:
 * Speaker with constant sound level and an animated prohibition / padlock overlay,
 * representing that the user cannot accidentally mute the device.
 */
@Composable
fun SoundControlVisual() {
    val warningColor = WarningAmber
    val infiniteTransition = rememberInfiniteTransition(label = "sound_anim")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sound_pulse"
    )
    val prohibitedAlpha by infiniteTransition.animateFloat(
        initialValue = 0.7f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "prohibited_alpha"
    )

    Box(
        modifier = Modifier.size(130.dp),
        contentAlignment = Alignment.Center
    ) {
        // Sound waves attempting to expand
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2, size.height / 2)
            drawCircle(
                color = warningColor.copy(alpha = 0.15f * pulse),
                radius = 50.dp.toPx() * pulse,
                center = center
            )
            drawCircle(
                color = warningColor.copy(alpha = 0.08f * pulse),
                radius = 62.dp.toPx() * pulse,
                center = center
            )
        }

        // Center volume icon
        Icon(
            imageVector = Icons.Default.VolumeUp,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(54.dp)
        )

        // Prohibition overlay (Red circle with diagonal slash)
        Canvas(modifier = Modifier.size(84.dp)) {
            val strokeWidth = 5.dp.toPx()
            val radius = size.minDimension / 2 - strokeWidth
            val center = Offset(size.width / 2, size.height / 2)

            // Red outer ring
            drawCircle(
                color = DangerRed.copy(alpha = prohibitedAlpha),
                radius = radius,
                center = center,
                style = Stroke(width = strokeWidth)
            )

            // Crossed diagonal bar
            val offsetVal = radius * 0.7071f
            drawLine(
                color = DangerRed.copy(alpha = prohibitedAlpha),
                start = Offset(center.x - offsetVal, center.y - offsetVal),
                end = Offset(center.x + offsetVal, center.y + offsetVal),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )
        }

        // Security lock badge in lower corner
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(4.dp)
                .size(28.dp)
                .clip(CircleShape)
                .background(DangerRed)
                .border(1.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/**
 * Adapted Phone Call Animation:
 * Handset with expanding sonar ripple waves in neon blue.
 */
@Composable
fun CustomCallVisual() {
    val blueColor = PrimaryBlueLight
    val infiniteTransition = rememberInfiniteTransition(label = "call_anim")
    val waveProgress by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "call_waves"
    )

    Box(
        modifier = Modifier.size(130.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2, size.height / 2)
            val maxRadius = 60.dp.toPx()

            // Multiple phase ripples
            val r1 = (maxRadius * waveProgress)
            val alpha1 = (1f - waveProgress).coerceIn(0f, 1f)
            drawCircle(
                color = blueColor.copy(alpha = alpha1 * 0.6f),
                radius = r1,
                center = center,
                style = Stroke(width = 3.dp.toPx())
            )

            val p2 = ((waveProgress + 0.5f) % 1.0f)
            val r2 = (maxRadius * p2)
            val alpha2 = (1f - p2).coerceIn(0f, 1f)
            drawCircle(
                color = blueColor.copy(alpha = alpha2 * 0.4f),
                radius = r2,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )
        }

        Box(
            modifier = Modifier
                .size(62.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(SuccessGreen, Color(0xFF0F7A3E))))
                .border(2.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Call,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(34.dp)
            )
        }
    }
}

/**
 * SMS and Messaging Animation:
 * Floating chat bubbles with typing indicator and pulsing microphone for voice-to-text.
 */
@Composable
fun CustomSmsVisual() {
    val blueColor = PrimaryBlueLight
    val infiniteTransition = rememberInfiniteTransition(label = "sms_anim")
    val floatOffset by infiniteTransition.animateFloat(
        initialValue = -6f,
        targetValue = 6f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bubble_float"
    )

    Box(
        modifier = Modifier.size(130.dp),
        contentAlignment = Alignment.Center
    ) {
        // Message bubble
        Box(
            modifier = Modifier
                .size(76.dp, 50.dp)
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 4.dp))
                .background(blueColor)
                .border(1.5.dp, Color.White, RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 4.dp)),
            contentAlignment = Alignment.Center
        ) {
            // Typing dots animation
            Canvas(modifier = Modifier.size(36.dp, 12.dp)) {
                val y = size.height / 2
                drawCircle(Color.White, radius = 3.dp.toPx(), center = Offset(size.width * 0.2f, y))
                drawCircle(Color.White, radius = 3.dp.toPx(), center = Offset(size.width * 0.5f, y + floatOffset))
                drawCircle(Color.White, radius = 3.dp.toPx(), center = Offset(size.width * 0.8f, y))
            }
        }

        // Voice dictation microphone badge
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 12.dp, bottom = 10.dp)
                .size(38.dp)
                .clip(CircleShape)
                .background(SuccessGreen)
                .border(2.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Mic,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Simplified Camera Animation:
 * Mechanical shutter blades rotating and aperture flash.
 */
@Composable
fun CustomCameraVisual() {
    val infiniteTransition = rememberInfiniteTransition(label = "camera_anim")
    val shutterRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 60f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shutter_rot"
    )

    Box(
        modifier = Modifier.size(130.dp),
        contentAlignment = Alignment.Center
    ) {
        // Lens body
        Box(
            modifier = Modifier
                .size(86.dp)
                .clip(CircleShape)
                .background(Color(0xFF141923))
                .border(3.dp, Color(0xFF3B4861), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            // Diaphragm aperture blades
            Canvas(modifier = Modifier.size(60.dp)) {
                val center = Offset(size.width / 2, size.height / 2)
                val radius = size.width / 2

                drawCircle(
                    color = Color(0xFF090D14),
                    radius = radius
                )

                // 6 aperture blade lines with rotation
                for (i in 0 until 6) {
                    val angle = Math.toRadians((i * 60 + shutterRotation).toDouble())
                    val startX = (center.x + Math.cos(angle) * (radius * 0.35f)).toFloat()
                    val startY = (center.y + Math.sin(angle) * (radius * 0.35f)).toFloat()
                    val endX = (center.x + Math.cos(angle + 0.8) * radius).toFloat()
                    val endY = (center.y + Math.sin(angle + 0.8) * radius).toFloat()

                    drawLine(
                        color = Color(0x66FFFFFF),
                        start = Offset(startX, startY),
                        end = Offset(endX, endY),
                        strokeWidth = 2.dp.toPx()
                    )
                }

                // Aperture center opening
                drawCircle(
                    color = Color(0xFF00FFC2).copy(alpha = 0.3f),
                    radius = 12.dp.toPx()
                )
            }

            Icon(
                imageVector = Icons.Default.PhotoCamera,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.size(30.dp)
            )
        }
    }
}

/**
 * Pinned Mode Animation:
 * Protective security shield with dashed confinement boundary ring.
 */
@Composable
fun PinnedModeVisual() {
    val blueColor = PrimaryBlueLight
    val infiniteTransition = rememberInfiniteTransition(label = "pinned_anim")
    val shieldGlow by infiniteTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shield_glow"
    )

    Box(
        modifier = Modifier.size(130.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2, size.height / 2)
            // Perimeter ring
            drawCircle(
                color = blueColor.copy(alpha = 0.2f * shieldGlow),
                radius = 56.dp.toPx(),
                style = Stroke(
                    width = 2.dp.toPx(),
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(15f, 15f))
                )
            )
        }

        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF1B3B6F), Color(0xFF0E1E38))))
                .border(2.dp, blueColor.copy(alpha = shieldGlow), RoundedCornerShape(20.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = blueColor,
                modifier = Modifier.size(36.dp)
            )
        }
    }
}

@Composable
fun GenericFeatureVisual() {
    Box(
        modifier = Modifier.size(100.dp),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.Lock,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(48.dp)
        )
    }
}
