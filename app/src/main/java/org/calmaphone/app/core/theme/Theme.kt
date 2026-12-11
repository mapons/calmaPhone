package org.calmaphone.app.core.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat

private fun colorSchemeFor(palette: AppPalette) = if (palette.isDark) {
    darkColorScheme(
        primary = PrimaryBlue,
        onPrimary = palette.textPrimary,
        primaryContainer = PrimaryBlueDark,
        onPrimaryContainer = palette.textPrimary,
        secondary = SuccessGreen,
        onSecondary = palette.textPrimary,
        error = DangerRed,
        onError = palette.textPrimary,
        background = palette.background,
        onBackground = palette.textPrimary,
        surface = palette.surface,
        onSurface = palette.textPrimary,
        surfaceVariant = palette.surfaceVariant,
        onSurfaceVariant = palette.textSecondary
    )
} else {
    lightColorScheme(
        primary = PrimaryBlue,
        onPrimary = androidx.compose.ui.graphics.Color.White,
        primaryContainer = PrimaryBlueDark,
        onPrimaryContainer = androidx.compose.ui.graphics.Color.White,
        secondary = SuccessGreen,
        onSecondary = androidx.compose.ui.graphics.Color.White,
        error = DangerRed,
        onError = androidx.compose.ui.graphics.Color.White,
        background = palette.background,
        onBackground = palette.textPrimary,
        surface = palette.surface,
        onSurface = palette.textPrimary,
        surfaceVariant = palette.surfaceVariant,
        onSurfaceVariant = palette.textSecondary
    )
}

/**
 * The app theme, with light and dark support.
 *
 * The theme is chosen by the caregiver in Settings -> Display & Format (default: light). Surface
 * and text colours are exposed through [LocalAppPalette] and its aliases (AppBackground,
 * AppSurface, TextPrimary...), so every screen follows a change with no extra wiring.
 *
 * @param darkTheme true = dark palette, false = high-contrast light palette (default).
 */
@Composable
fun CalmaLauncherTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) DarkPalette else LightPalette
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                    // Ignored from Android 15 on (edge-to-edge by decree); needed below it.
                    @Suppress("DEPRECATION")
                    window.statusBarColor = android.graphics.Color.TRANSPARENT
                    @Suppress("DEPRECATION")
                    window.navigationBarColor = android.graphics.Color.TRANSPARENT
                }
                // In the light theme the system bars' icons must be dark if they ever appear.
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !palette.isDark
                controller.isAppearanceLightNavigationBars = !palette.isDark
            }
        }
    }

    // A cap on the system font-scale multiplier.
    //
    // This app ALREADY uses giant type by design: 26sp headings, 18sp buttons. On a phone with
    // the system font size at maximum, that gets multiplied again and text is clipped everywhere
    // -- which is exactly what happens to the senior who turned the system font up because they
    // could not read some OTHER app. Their preference is not ignored here: it is allowed to grow
    // by 15%, which the buttons absorb, and no further. Anyone who needs larger type has it in
    // Settings -> Display & Format, through buttons per row, which genuinely enlarges.
    val systemDensity = LocalDensity.current
    val cappedDensity = Density(
        density = systemDensity.density,
        fontScale = systemDensity.fontScale.coerceAtMost(MAX_FONT_SCALE)
    )

    CompositionLocalProvider(
        LocalAppPalette provides palette,
        LocalDensity provides cappedDensity
    ) {
        MaterialTheme(
            colorScheme = colorSchemeFor(palette),
            typography = SeniorTypography,
            content = content
        )
    }
}

/** System font scaling cap within the application. See [CalmaLauncherTheme]. */
private const val MAX_FONT_SCALE = 1.30f

