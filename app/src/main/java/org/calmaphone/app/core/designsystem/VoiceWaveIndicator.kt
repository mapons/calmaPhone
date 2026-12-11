package org.calmaphone.app.core.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.calmaphone.app.core.theme.AssistantPurpleLight
import org.calmaphone.app.core.theme.PrimaryBlueLight
import kotlinx.coroutines.delay

@Composable
fun VoiceWaveIndicator(
    isSpeaking: Boolean,
    modifier: Modifier = Modifier,
    barCount: Int = 5
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val animatables = remember {
            List(barCount) { Animatable(20f) }
        }

        animatables.forEachIndexed { index, animatable ->
            LaunchedEffect(isSpeaking) {
                if (isSpeaking) {
                    delay((index * 80).toLong())
                    animatable.animateTo(
                        targetValue = if (index % 2 == 0) 70f else 90f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 350 + (index * 60), easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Reverse
                        )
                    )
                } else {
                    animatable.animateTo(20f, tween(200))
                }
            }

            Box(
                modifier = Modifier
                    .width(10.dp)
                    .height(animatable.value.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(AssistantPurpleLight, PrimaryBlueLight)
                        )
                    )
            )
        }
    }
}
