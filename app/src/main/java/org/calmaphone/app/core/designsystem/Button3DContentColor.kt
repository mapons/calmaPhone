package org.calmaphone.app.core.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import org.calmaphone.app.core.theme.TextPrimary

/**
 * Text and icon colour for each 3D button style.
 *
 * Exists because hardcoding `Color.White` is right over the saturated styles (Primary, Success,
 * Danger, Assistant) but wrong twice over:
 *
 * - On [Button3DStyle.Surface] the button is white (#FFFFFF) to near-white (#E3E7ED) in the light
 *   theme, so white content sits at roughly 1.0:1 to 1.24:1 -- the control is simply invisible.
 *   The light theme is a first-class, admin-selectable mode, not a debug affordance (C-01).
 * - On [Button3DStyle.Warning] the button is amber. White on amber is about 2:1, a WCAG failure;
 *   black is about 11:1, which is why every call site that got this right passes black by hand.
 *   The helper used to return white here, so adopting it blindly would have BROKEN the
 *   temporary-silence buttons rather than fixing them.
 */
@Composable
fun contentColorFor3DStyle(style: Button3DStyle): Color = when (toneFor3DStyle(style)) {
    Button3DContentTone.THEME_TEXT -> TextPrimary
    Button3DContentTone.BLACK -> Color.Black
    Button3DContentTone.WHITE -> Color.White
}

/** What kind of content a 3D style needs, separated from the theme so it can be unit-tested. */
enum class Button3DContentTone { THEME_TEXT, WHITE, BLACK }

/**
 * The readability decision itself.
 *
 * Kept apart from [contentColorFor3DStyle] because that one resolves TextPrimary from the theme and
 * is therefore only reachable from a composition. The rule is what must not regress, so the rule is
 * what gets a test.
 */
fun toneFor3DStyle(style: Button3DStyle): Button3DContentTone = when (style) {
    // Near-white button in the light theme: needs dark content, following the theme so it stays
    // correct in dark mode too.
    Button3DStyle.Surface -> Button3DContentTone.THEME_TEXT
    // Amber: white is about 2:1 here, black about 11:1.
    Button3DStyle.Warning -> Button3DContentTone.BLACK
    // Saturated tones: white keeps high contrast in both themes.
    else -> Button3DContentTone.WHITE
}
