package org.calmaphone.app.core.theme

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The design tokens the restyle is built on (D-03).
 *
 * The app had grown 25 distinct font sizes, 10 corner radii, 15 button heights and 219 colour
 * literals spread across the screens. Nothing was wrong with any single one of them; the problem
 * is that "make the text bigger" was not a change anyone could make. It meant finding 110
 * occurrences of `13.sp` and deciding, one at a time, which were the same decision.
 *
 * These values are the ones the app already converged on, named. Migration is per screen: a screen
 * is on the design system when it references these instead of literals, and Home goes first
 * because it is the surface every other screen is being restyled to match.
 */

/** Vertical and horizontal rhythm. */
object Spacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp

    /** Gutter between tiles in a Home-style grid. */
    val grid = 14.dp

    /** Inset from the screen edge on a full-screen senior surface. */
    val screenEdge = 14.dp
}

/** Corner radii. The app used 18.dp for cards and 12–16.dp for controls; that is kept. */
object Radius {
    val sm = 8.dp
    val control = 12.dp
    val button = 16.dp
    val card = 18.dp
    val sheet = 24.dp
    val hero = 28.dp
}

/**
 * Touch target heights.
 *
 * The product tenet is 64–80dp for anything the senior presses. [minimum] is Android's 48dp floor
 * and applies only to caregiver-facing admin controls, which are used by someone with steady hands
 * looking at the screen deliberately.
 */
object TouchTarget {
    val minimum = 48.dp
    val comfortable = 64.dp
    val large = 80.dp

    /** Answering a call, or any single action that must be impossible to miss. */
    val hero = 96.dp

    /** The fixed bottom bar that carries the back button on every non-Home screen. */
    val bottomBar = 84.dp
}



/**
 * Type roles, in the sizes this audience needs.
 *
 * `SeniorTypography` covers text that goes through `MaterialTheme.typography`; a great deal of
 * this app sets `fontSize` directly, and these are the sizes it should set. The important number
 * is [MINIMUM_SENIOR]: below it, text on a screen the senior reads is not a style choice but a
 * defect. [status] is the one documented exception -- a battery percentage or signal label sitting
 * next to the glyph that already carries the meaning.
 */
object TextSize {
    val hero = 40.sp
    val display = 32.sp
    val title = 26.sp
    val subtitle = 22.sp
    val body = 20.sp
    val label = 18.sp

    /** Status-bar glyph labels, which are read as decoration next to an icon. */
    val status = 15.sp

    /** Anything a senior is expected to read must be at least this size. */
    val MINIMUM_SENIOR = 18.sp

    /** Caregiver-facing admin controls and configuration dialogs floor. */
    val caregiverFloor = 16.sp
    val MINIMUM_CAREGIVER = 14.sp
}


/** Elevation offsets for the tactile 3D treatment. */
object Depth {
    /** How far the shadow layer sits below a raised surface. */
    val raised = 6.dp

    /** How far a pressed surface travels down. */
    val pressTravel = 4.dp
}
