package org.calmaphone.app.core.designsystem

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import org.calmaphone.app.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** How a press on a [longPressGate] ended. Kept apart so the two null cases cannot merge (D-02). */
private enum class HoldOutcome { RELEASED_EARLY, CANCELLED }

/**
 * Sustained press gate protecting against accidental clicks.
 *
 * For critical actions senior users should never trigger by accident (e.g. Admin Settings, SOS),
 * a simple tap is too easy to touch inadvertently. Action only triggers if held for [holdMillis].
 * If released earlier, a brief hint banner explains why.
 *
 * [onProgress] receives the hold fraction from 0f to 1f while pressed, and resets to 0f on release.
 */
fun Modifier.longPressGate(
    holdMillis: Long = 1500L,
    hintText: String? = null,
    enabled: Boolean = true,
    onProgress: ((Float) -> Unit)? = null,
    onActivated: () -> Unit
): Modifier = composed {
    val view = LocalView.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val resolvedHint = hintText ?: context.getString(R.string.hold_to_open)
    // T-214 (P-07): the hint goes to the half of the screen the control is not in. At the top it
    // covered the admin gear, so the hold it asked for landed on the banner and only dismissed it.
    val hintPlacement = remember { mutableStateOf(SeniorBannerPlacement.Top) }

    this
        .onGloballyPositioned { coordinates ->
            val windowHeight = view.rootView.height
            if (windowHeight > 0) {
                hintPlacement.value = if (coordinates.boundsInWindow().center.y < windowHeight / 2f) {
                    SeniorBannerPlacement.Bottom
                } else {
                    SeniorBannerPlacement.Top
                }
            }
        }
        // U-06: merged, for the same reason as seniorClickable. This one gates the admin gear
        // and SOS, so only its announcement changes -- the hold barrier for touch is untouched,
        // and TalkBack keeps activating directly, which is the documented intent.
        .semantics(mergeDescendants = true) {
            role = Role.Button
            // Accessibility TalkBack activates directly without hold barrier
            onClick { onActivated(); true }
        }
        .pointerInput(enabled, holdMillis, resolvedHint) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                SeniorHaptics.tap(view)
                onProgress?.invoke(0f)

                var progressJob: Job? = null
                try {
                    if (onProgress != null) {
                        progressJob = scope.launch {
                            val tickMs = 16L
                            var elapsed = 0L
                            while (isActive) {
                                delay(tickMs)
                                elapsed += tickMs
                                val fraction = (elapsed.toFloat() / holdMillis).coerceIn(0f, 1f)
                                onProgress(fraction)
                                if (fraction >= 1f) break
                            }
                        }
                    }

                    // D-02: three outcomes, not two.
                    // Wrapping the inner result keeps the two nulls apart.
                    val outcome = withTimeoutOrNull(holdMillis) {
                        if (waitForUpOrCancellation() != null) HoldOutcome.RELEASED_EARLY else HoldOutcome.CANCELLED
                    }
                    progressJob?.cancel()

                    when (outcome) {
                        // The timeout won: the finger is still down. This is the only activation.
                        null -> {
                            onProgress?.invoke(1f)
                            SeniorHaptics.longPress(view)
                            onActivated()
                            // Consume subsequent UP event so it is not processed as a tap
                            waitForUpOrCancellation()
                            onProgress?.invoke(0f)
                        }
                        // Lifted deliberately before the hold completed: explain why nothing happened.
                        HoldOutcome.RELEASED_EARLY -> {
                            onProgress?.invoke(0f)
                            context.showSeniorBanner(resolvedHint, placement = hintPlacement.value)
                        }
                        // Dragged out of bounds or taken by a scroll: the user was not aiming at this
                        // control. Say nothing, and above all do not act.
                        HoldOutcome.CANCELLED -> {
                            onProgress?.invoke(0f)
                        }
                    }
                } finally {
                    progressJob?.cancel()
                    onProgress?.invoke(0f)
                }
            }
        }
}

/**
 * Sustained press container with an optional visual progress slot (T-203).
 */
@Composable
fun LongPressGateBox(
    onActivated: () -> Unit,
    modifier: Modifier = Modifier,
    holdMillis: Long = 1500L,
    hintText: String? = null,
    enabled: Boolean = true,
    progressSlot: @Composable (BoxScope.(progress: Float) -> Unit)? = null,
    content: @Composable BoxScope.(progress: Float) -> Unit
) {
    var progress by remember { mutableFloatStateOf(0f) }
    Box(
        modifier = modifier.longPressGate(
            holdMillis = holdMillis,
            hintText = hintText,
            enabled = enabled,
            onProgress = { progress = it },
            onActivated = onActivated
        )
    ) {
        content(progress)
        progressSlot?.invoke(this, progress)
    }
}
