package org.calmaphone.app.features.intro

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import kotlinx.coroutines.delay
import androidx.compose.ui.res.stringResource

/**
 * Corporate intro / splash screen for Calma Launcher.
 *
 * Composed of:
 * - Gradient background from navy blue to teal.
 * - Sharp logo occupying 80% of width and vertically centered.
 * - App title text directly beneath the logo.
 * - Support for auto-dismiss timer, tap to proceed, or onboarding proceed button.
 */
@Composable
fun CalmaIntroScreen(
    onProceed: (() -> Unit)? = null,
    showProceedButton: Boolean = false,
    buttonText: String? = null,
    autoDismissMillis: Long? = null,
    modifier: Modifier = Modifier
) {
    val resolvedButtonText = buttonText ?: stringResource(R.string.wizard_start_button)

    // Auto-dismiss if timer specified
    if (autoDismissMillis != null && onProceed != null) {
        LaunchedEffect(Unit) {
            delay(autoDismissMillis)
            onProceed()
        }
    }

    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        visible = true
    }

    val clickModifier = if (onProceed != null && !showProceedButton) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null
        ) {
            onProceed()
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            // C-14: the same three-stop diagonal gradient the starting window paints, drawn as a
            // brush instead of decoding a 1080x2400 RGBA PNG (9.89 MB of ARGB_8888) a second time.
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF112D44),
                        Color(0xFF14596B),
                        Color(0xFF188B6B)
                    )
                )
            )
            .then(clickModifier),
        contentAlignment = Alignment.Center
    ) {

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(animationSpec = tween(600)) + slideInVertically(
                animationSpec = tween(600),
                initialOffsetY = { it / 8 }
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // Centered logo occupying 80% width
                Image(
                    painter = painterResource(id = R.drawable.ic_calma_intro_logo),
                    contentDescription = stringResource(R.string.cd_app_logo),
                    modifier = Modifier
                        .fillMaxWidth(0.80f)
                        .aspectRatio(1f),
                    contentScale = ContentScale.Fit
                )

                Spacer(modifier = Modifier.height(28.dp))

                // App title text below logo
                Text(
                    text = stringResource(R.string.app_name),
                    color = Color.White,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    letterSpacing = 0.5.sp
                )

                if (showProceedButton && onProceed != null) {
                    Spacer(modifier = Modifier.height(40.dp))
                    Elevated3DButton(
                        onClick = onProceed,
                        style = Button3DStyle.Primary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 28.dp),
                        height = 64.dp
                    ) {
                        Text(
                            text = resolvedButtonText,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            lineHeight = 24.sp,
                            maxLines = 2,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}
