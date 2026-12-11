package org.calmaphone.app.core.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Call
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.core.theme.TextPrimary

import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.res.stringResource
import org.calmaphone.app.R

import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.TextSize
import org.calmaphone.app.core.theme.TouchTarget

@Composable
fun Keypad3D(
    onDigitClick: (String) -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier,
    onCallClick: (() -> Unit)? = null,
    showCallButton: Boolean = false,
    confirmButtonText: String? = null,
    onConfirmClick: (() -> Unit)? = null,
    /**
     * S-18: play the digit's tone on each press, as a phone keypad does. Off by default: the PIN
     * keypad must not announce the digits being typed.
     */
    playTones: Boolean = false,
    /**
     * T-213 R-10: a PIN pad shows digits only. The dialer's `*`, `#` and the long-press `+` on
     * `0` mean nothing there and invite stray taps.
     */
    digitsOnly: Boolean = false,
    /**
     * T-316: minimum height of every key. A short screen (the in-call keypad on a small phone)
     * passes [Keypad3DDefaults.CompactKeyHeight]; the keys still grow together if their content
     * needs more.
     */
    keyHeight: Dp = Keypad3DDefaults.KeyHeight,
    /**
     * T-216 K-02: the in-call tones keypad has nothing to delete -- a tone once sent is gone -- and
     * its dead delete key was a red bar right above HANG UP.
     */
    showDelete: Boolean = true
) {
    val toneGenerator = androidx.compose.runtime.remember(playTones) {
        if (!playTones) null else try {
            android.media.ToneGenerator(android.media.AudioManager.STREAM_DTMF, TONE_VOLUME)
        } catch (e: RuntimeException) {
            null // No tone hardware or too many generators: the keypad still works silently.
        }
    }
    androidx.compose.runtime.DisposableEffect(toneGenerator) {
        onDispose { toneGenerator?.release() }
    }

    val keys = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        if (digitsOnly) listOf("", "0", "") else listOf("*", "0", "#")
    )
    val hasBottomRow = showDelete || onConfirmClick != null || (showCallButton && onCallClick != null)
    val rowCount = keys.size + if (hasBottomRow) 1 else 0

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // T-216 K-01: keys fit the height the screen can give. The PIN pad does not scroll, and on
        // a 320x640 phone five rows of 68 dp pushed delete and OK off the screen. A scrolling
        // parent (the dial pad, the call screen) gives unbounded height and keeps [keyHeight].
        val fittedKeyHeight = if (constraints.hasBoundedHeight) {
            ((maxHeight - KEY_SPACING * (rowCount - 1)) / rowCount)
                .coerceIn(minOf(MIN_KEY_HEIGHT, keyHeight), keyHeight)
        } else {
            keyHeight
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(KEY_SPACING)
        ) {
            // T-303: one height for all twelve digit keys. A key's height is a minimum, so a key whose
            // content outgrows it (the "0" key carries the digit and a "+", and an OEM system font can
            // be taller than Roboto) grows. The intrinsic height of this column is four times its
            // tallest row, and the equal weights hand every row that same height.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                verticalArrangement = Arrangement.spacedBy(KEY_SPACING)
            ) {
                keys.forEach { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(KEY_SPACING)
                    ) {
                        row.forEach { digit ->
                            if (digit.isEmpty()) {
                                Spacer(modifier = Modifier.weight(1f))
                                return@forEach
                            }
                            DigitKey(
                                digit = digit,
                                showPlus = digit == "0" && !digitsOnly,
                                playTones = playTones,
                                keyHeight = fittedKeyHeight,
                                onClick = {
                                    toneFor(digit)?.let { toneGenerator?.startTone(it, TONE_MS) }
                                    onDigitClick(digit)
                                },
                                onLongClick = if (digit == "0" && !digitsOnly) { { onDigitClick("+") } } else null,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                    }
                }
            }

            // Bottom row with Delete and Call: its buttons grow together as well.
            if (hasBottomRow) Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(KEY_SPACING)
            ) {
                if (showDelete) Elevated3DButton(
                    onClick = onDeleteClick,
                    soundFeedback = playTones,
                    debounceMillis = KEYPAD_DEBOUNCE_MS,
                    style = Button3DStyle.Danger,
                    height = fittedKeyHeight,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Backspace,
                        contentDescription = stringResource(R.string.cd_keypad_delete),
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }

                if (onConfirmClick != null) {
                    Elevated3DButton(
                        onClick = onConfirmClick,
                        soundFeedback = playTones,
                        style = Button3DStyle.Success,
                        height = fittedKeyHeight,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .weight(if (confirmButtonText != null) 2f else 1f)
                            .fillMaxHeight()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = if (confirmButtonText != null) null else (confirmButtonText ?: "OK"),
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                        if (confirmButtonText != null) {
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = confirmButtonText,
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }
                }

                if (showCallButton && onCallClick != null) {
                    Elevated3DButton(
                        onClick = onCallClick,
                        soundFeedback = playTones,
                        style = Button3DStyle.Success,
                        height = fittedKeyHeight,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .weight(2f)
                            .fillMaxHeight()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Call,
                            contentDescription = stringResource(R.string.cd_keypad_call),
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            text = stringResource(R.string.keypad_call_action),
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }
        }
    }
}

/** One digit key; [modifier] carries the row weight and the shared height. */
@Composable
private fun DigitKey(
    digit: String,
    showPlus: Boolean,
    playTones: Boolean,
    keyHeight: Dp,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Elevated3DButton(
        onClick = onClick,
        soundFeedback = playTones,
        // T-215: a digit is often typed twice in a row ("00", a PIN like 1100).
        debounceMillis = KEYPAD_DEBOUNCE_MS,
        onLongClick = onLongClick,
        style = Button3DStyle.Surface,
        height = keyHeight,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = digit,
                color = TextPrimary,
                fontSize = if (showPlus) 28.sp else 32.sp,
                fontWeight = FontWeight.Black
            )
            if (showPlus) {
                Text(
                    text = "+",
                    color = TextSecondary,
                    fontSize = TextSize.label,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.overlapAbove(PLUS_OVERLAP)
                )
            }
        }
    }
}

/**
 * T-303: moves the element up by [overlap] into whatever sits above it AND measures it that much
 * shorter. The "+" under the "0" was already drawn 4dp up with `offset`, which moves only the
 * drawing: the key still made room for the full stack, so at the 1.30 font cap the "0" key needed
 * 71dp and every key would grow to match it. Measured as drawn, the stack fits the 68dp minimum.
 */
private fun Modifier.overlapAbove(overlap: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val overlapPx = overlap.roundToPx().coerceAtMost(placeable.height)
    layout(placeable.width, placeable.height - overlapPx) {
        placeable.place(0, -overlapPx)
    }
}

object Keypad3DDefaults {

    /** Minimum height of every key; above it (a taller system font) the keys grow together. */
    val KeyHeight: Dp = 68.dp

    /**
     * T-316: the compact key, for a keypad that shares a short screen with a button that must
     * stay full size. It is the senior comfortable touch target, never smaller.
     */
    val CompactKeyHeight: Dp = TouchTarget.comfortable
}

private val KEY_SPACING = 10.dp

/** The smallest key on a short screen: the platform's minimum touch target. */
private val MIN_KEY_HEIGHT = 48.dp

/** How far the "+" of the "0" key tucks up into the digit's line box. */
private val PLUS_OVERLAP = 4.dp

private const val TONE_VOLUME = 80
private const val TONE_MS = 120

private fun toneFor(digit: String): Int? = when (digit) {
    "0" -> android.media.ToneGenerator.TONE_DTMF_0
    "1" -> android.media.ToneGenerator.TONE_DTMF_1
    "2" -> android.media.ToneGenerator.TONE_DTMF_2
    "3" -> android.media.ToneGenerator.TONE_DTMF_3
    "4" -> android.media.ToneGenerator.TONE_DTMF_4
    "5" -> android.media.ToneGenerator.TONE_DTMF_5
    "6" -> android.media.ToneGenerator.TONE_DTMF_6
    "7" -> android.media.ToneGenerator.TONE_DTMF_7
    "8" -> android.media.ToneGenerator.TONE_DTMF_8
    "9" -> android.media.ToneGenerator.TONE_DTMF_9
    "*" -> android.media.ToneGenerator.TONE_DTMF_S
    "#" -> android.media.ToneGenerator.TONE_DTMF_P
    else -> null
}
