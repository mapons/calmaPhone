package org.calmaphone.app.core.designsystem

import android.os.SystemClock
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch

/**
 * DRAG-TOLERANT click gesture, tailored for senior users.
 *
 * Problem solved: senior users press inside a button, unintentionally drag their finger, and
 * lift outside. Standard Modifier.clickable cancels that gesture by default. For the user,
 * this feels like a broken button: they retry, press harder, and become frustrated.
 * This is among the most frequent usability complaints in senior interfaces.
 *
 * Here, clicks trigger upon releasing the finger anywhere -- including outside the button's own
 * bounds. Scrolling still wins: the gesture is abandoned only when an ancestor CONSUMES the
 * pointer, which is what a scrollable container does when it takes over a drag.
 *
 * Includes debounce filtering against tremors causing accidental double presses,
 * and declares manual button semantics: ensuring accessibility tools like TalkBack
 * correctly announce and activate the component.
 *
 * @param interactionSource optional source receiving press interactions for animation.
 * @param debounceMillis a second click on this control within this window is taken as the same
 *   press. [KEYPAD_DEBOUNCE_MS] for keys that are meant to be pressed repeatedly.
 * @param onLongClick optional callback triggered on holding down for the platform long-press duration.
 */
fun Modifier.seniorClickable(
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    debounceMillis: Long = SENIOR_DEBOUNCE_MS,
    hapticFeedback: Boolean = true,
    soundFeedback: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier = composed {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val lastTrigger = remember { longArrayOf(NEVER_CLICKED) }

    // T-215: timed on the monotonic uptime clock (the event's own time for a touch). The wall clock
    // can be set back, by the network or by hand, and a button whose last click then lay "in the
    // future" stayed dead until the clock caught up. A time earlier than the last click lets the
    // click through instead of blocking it.
    val triggerSafeClick = { now: Long ->
        val last = lastTrigger[0]
        if (enabled && (last == NEVER_CLICKED || now < last || now - last > debounceMillis)) {
            lastTrigger[0] = now
            if (hapticFeedback) SeniorHaptics.confirm(view)
            if (soundFeedback) SeniorSoundPlayer.playClick()
            onClick()
        }
    }

    val triggerSafeLongClick = {
        if (enabled && onLongClick != null) {
            if (hapticFeedback) SeniorHaptics.confirm(view)
            onLongClick()
        }
    }

    this
        // U-06: mergeDescendants matters. Without it the button's own node is separate from the
        // labelled Icon and Text inside it, so TalkBack focus lands on the children -- which carry
        // the description but no action -- and the actionable node is unlabelled. The button reads
        // as "unlabelled button" and the label reads as unclickable text. With merging, one node
        // carries both, which is what a screen-reader user needs on a kiosk device they cannot exit.
        .semantics(mergeDescendants = true) {
            role = Role.Button
            onClick { triggerSafeClick(SystemClock.uptimeMillis()); true }
            if (onLongClick != null) {
                onLongClick { triggerSafeLongClick(); true }
            }
            if (!enabled) disabled()
        }
        .pointerInput(enabled, onLongClick) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val press = PressInteraction.Press(down.position)
                scope.launch { source.emit(press) }

                // D-01: the release is awaited by hand instead of with waitForUpOrCancellation().
                //
                // That helper cancels the gesture as soon as a pointer leaves the element's
                // bounds, which is precisely the case this modifier exists to tolerate: a senior
                // presses the button, their finger drifts off the edge, and they lift. The KDoc
                // above promised the click still fires; it did not. The button felt broken, and
                // the usual reaction is to press again, harder.
                //
                // Only a CONSUMED change cancels here -- that is a scrollable parent taking over
                // the drag, which must still win, so scrolling a list of contacts never dials.
                //
                // The Final pass has to be awaited for that to work: Main runs child before
                // parent, so a scrollable ancestor has not consumed anything yet when this
                // element sees the event. Final runs parent before child, which is where the
                // scroll's claim becomes visible. This mirrors waitForUpOrCancellation exactly,
                // minus its out-of-bounds check -- that omission is the whole point.
                var cancelled = false
                var release: androidx.compose.ui.input.pointer.PointerInputChange? = null
                var hasLongClicked = false

                if (onLongClick != null) {
                    try {
                        withTimeout(viewConfiguration.longPressTimeoutMillis) {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || change.isConsumed) {
                                    cancelled = true
                                    break
                                }
                                if (!change.pressed) {
                                    release = change
                                    break
                                }
                                val afterAncestors = awaitPointerEvent(PointerEventPass.Final)
                                if (afterAncestors.changes.any { it.isConsumed }) {
                                    cancelled = true
                                    break
                                }
                            }
                        }
                    } catch (_: androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException) {
                        hasLongClicked = true
                        triggerSafeLongClick()
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                break
                            }
                            val afterAncestors = awaitPointerEvent(PointerEventPass.Final)
                            if (afterAncestors.changes.any { it.isConsumed }) {
                                cancelled = true
                                break
                            }
                        }
                    }
                } else {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null) {
                            // The pointer vanished without an up: nothing to act on.
                            cancelled = true
                            break
                        }
                        if (change.isConsumed) {
                            cancelled = true
                            break
                        }
                        if (!change.pressed) {
                            release = change
                            break
                        }
                        val afterAncestors = awaitPointerEvent(PointerEventPass.Final)
                        if (afterAncestors.changes.any { it.isConsumed }) {
                            cancelled = true
                            break
                        }
                    }
                }

                val finalRelease = release
                if (!cancelled && finalRelease != null && !hasLongClicked) {
                    finalRelease.consume()
                    scope.launch { source.emit(PressInteraction.Release(press)) }
                    triggerSafeClick(finalRelease.uptimeMillis)
                } else {
                    scope.launch {
                        if (hasLongClicked) {
                            source.emit(PressInteraction.Release(press))
                        } else {
                            source.emit(PressInteraction.Cancel(press))
                        }
                    }
                }
            }
        }
}

/** Tremor protection: a second click on the same control within this window is the same press. */
const val SENIOR_DEBOUNCE_MS = 300L

/**
 * T-214 P-17: keypad keys. At 300 ms two quick taps on one key entered one digit, so "00" became
 * "0" on the dial pad and a PIN with a repeated digit failed. A finger bouncing on the glass
 * lands within a few tens of milliseconds; a deliberate second tap rarely comes before 150.
 */
const val KEYPAD_DEBOUNCE_MS = 120L

private const val NEVER_CLICKED = Long.MIN_VALUE
