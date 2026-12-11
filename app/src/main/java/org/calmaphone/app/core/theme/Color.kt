package org.calmaphone.app.core.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// ============================================================================
// ACCENT COLORS (High Contrast WCAG AAA)
// They are constants: they work the same on light and dark backgrounds because they always
// use white text on top (3D buttons, status icons, alerts).
// ============================================================================
val PrimaryBlue = Color(0xFF1E88E5)
val PrimaryBlueDark = Color(0xFF0D47A1)

val SuccessGreen = Color(0xFF2E7D32)
val SuccessGreenLight = Color(0xFF66BB6A)
val SuccessGreenDark = Color(0xFF1B5E20)

val DangerRed = Color(0xFFC62828)
val DangerRedLight = Color(0xFFEF5350)
val DangerRedDark = Color(0xFF8E0000)

val WarningAmberLight = Color(0xFFFFB300)
val WarningAmberDark = Color(0xFFC43E00)

val AssistantPurpleLight = Color(0xFF9C27B0)

// ============================================================================
// THEME-DEPENDENT PALETTE (light / dark)
// ============================================================================

/**
 * Surface and text palette reacting to the theme selected by
 * administrator in Settings -> Display & Format (default: dark).
 *
 * Accent colors (blue, green, red, amber) remain invariant across themes:
 * high-contrast constants shared by both themes.
 */
data class AppPalette(
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accentLight: Color,
    val warning: Color,
    val bevelHighlight: Color,
    val bevelShadow: Color,

    // D-06: the senior surfaces, which used to hold their colours as private hex literals in
    // whichever file drew them. The Home tiles, the notification feed and the status controls
    // therefore looked identical in both themes: a caregiver switching to the light theme got a
    // light background with the dark theme's surfaces still sitting on it.
    /** Home grid tile, and the label on it. */
    val tileSurface: Color,
    val onTileSurface: Color,
    /** Notification feed card, and the two text weights on it. */
    val feedSurface: Color,
    val onFeedSurface: Color,
    val onFeedSurfaceVariant: Color,
    /** Status-bar glyphs: connected, and not. */
    val statusActive: Color,
    val statusInactive: Color,
    /** The small square controls in the status bar (admin gear, silence). */
    val controlBorder: Color,
    val controlIcon: Color,
    /** The hairline that gives a raised surface its lit edge. */
    val bevelBorder: Color,

    val isDark: Boolean
)

val DarkPalette = AppPalette(
    background = Color(0xFF000000),
    surface = Color(0xFF1E2228),
    surfaceVariant = Color(0xFF2B303A),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFCFD8DC),
    accentLight = Color(0xFF64B5F6),
    warning = Color(0xFFFF8F00),
    bevelHighlight = Color(0x66FFFFFF),
    bevelShadow = Color(0x88000000),
    tileSurface = Color(0xFF91A3B8),
    onTileSurface = Color(0xFF0F172A),
    feedSurface = Color(0xFFD6DFE8),
    onFeedSurface = Color(0xFF0F172A),
    onFeedSurfaceVariant = Color(0xFF475569),
    statusActive = Color(0xFF22C55E),
    statusInactive = Color(0xFF8896A6),
    controlBorder = Color(0xFF2B303A),
    controlIcon = Color(0xFF9EABB8),
    bevelBorder = Color(0x33FFFFFF),
    isDark = true
)

/**
 * High-contrast light theme: very bright backgrounds with near-black text
 * (AAA contrast), maintaining the same saturated accents.
 */
val LightPalette = AppPalette(
    background = Color(0xFFF2F4F7),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE3E7ED),
    textPrimary = Color(0xFF10161C),
    textSecondary = Color(0xFF44515E),
    accentLight = Color(0xFF0D47A1),
    warning = Color(0xFFB35A00),
    bevelHighlight = Color(0x88FFFFFF),
    bevelShadow = Color(0x55000000),
    // The tile keeps its slate blue: it reads as a raised object on either ground, and the dark
    // label on it is what the senior has learned to recognise.
    tileSurface = Color(0xFF91A3B8),
    onTileSurface = Color(0xFF0F172A),
    // The feed card cannot keep its: a pale card on a pale background is a card the reader cannot
    // find. White separates it from the light ground the way the pale card separates it from black.
    feedSurface = Color(0xFFFFFFFF),
    onFeedSurface = Color(0xFF10161C),
    onFeedSurfaceVariant = Color(0xFF44515E),
    statusActive = Color(0xFF15803D),
    statusInactive = Color(0xFF64748B),
    controlBorder = Color(0xFFD1D5DB),
    controlIcon = Color(0xFF9CA3AF),
    // A white hairline on a white card is not a hairline. Dark, and just as faint.
    bevelBorder = Color(0x22000000),
    isDark = false
)

val LocalAppPalette = staticCompositionLocalOf { DarkPalette }

// ============================================================================
// THEME-DEPENDENT COLOR ALIASES
// Used just like constants inside composables, but they resolve against
// the active palette. Outside a @Composable, use LocalAppPalette/DarkPalette.
// ============================================================================

val AppBackground: Color
    @Composable @ReadOnlyComposable get() = LocalAppPalette.current.background

val AppSurface: Color
    @Composable @ReadOnlyComposable get() = LocalAppPalette.current.surface

val AppSurfaceVariant: Color
    @Composable @ReadOnlyComposable get() = LocalAppPalette.current.surfaceVariant

val TextPrimary: Color
    @Composable @ReadOnlyComposable get() = LocalAppPalette.current.textPrimary

val TextSecondary: Color
    @Composable @ReadOnlyComposable get() = LocalAppPalette.current.textSecondary

/** Light blue on a dark background / dark blue on a light background (legibility) */
val PrimaryBlueLight: Color
    @Composable @ReadOnlyComposable get() = LocalAppPalette.current.accentLight

/** Warning amber, darkened in the light theme to keep contrast */
val WarningAmber: Color
    @Composable @ReadOnlyComposable get() = LocalAppPalette.current.warning

val BevelHighlight: Color
    @Composable @ReadOnlyComposable get() = LocalAppPalette.current.bevelHighlight

val BevelShadow: Color
    @Composable @ReadOnlyComposable get() = LocalAppPalette.current.bevelShadow

val TileSurface: Color
    @Composable @ReadOnlyComposable get() = LocalAppPalette.current.tileSurface

val OnTileSurface: Color
    @Composable @ReadOnlyComposable get() = LocalAppPalette.current.onTileSurface

val FeedSurface: Color
    @Composable @ReadOnlyComposable get() = LocalAppPalette.current.feedSurface

val OnFeedSurface: Color
    @Composable @ReadOnlyComposable get() = LocalAppPalette.current.onFeedSurface

val OnFeedSurfaceVariant: Color
    @Composable @ReadOnlyComposable get() = LocalAppPalette.current.onFeedSurfaceVariant

val StatusActive: Color
    @Composable @ReadOnlyComposable get() = LocalAppPalette.current.statusActive

val StatusInactive: Color
    @Composable @ReadOnlyComposable get() = LocalAppPalette.current.statusInactive

val ControlBorder: Color
    @Composable @ReadOnlyComposable get() = LocalAppPalette.current.controlBorder

val ControlIcon: Color
    @Composable @ReadOnlyComposable get() = LocalAppPalette.current.controlIcon

val BevelBorder: Color
    @Composable @ReadOnlyComposable get() = LocalAppPalette.current.bevelBorder
