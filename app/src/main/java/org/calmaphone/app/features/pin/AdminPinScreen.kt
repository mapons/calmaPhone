package org.calmaphone.app.features.pin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.SeniorHaptics
import org.calmaphone.app.core.designsystem.Keypad3D
import org.calmaphone.app.core.policy.PinAttemptLedger
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.DangerRed
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AdminPinScreen(
    onPinSuccess: () -> Unit,
    onNavigateBack: () -> Unit,
    pinManagerOverride: org.calmaphone.app.core.contracts.IPinSecurityManager? = null
) {
    val context = LocalContext.current
    val pinManager = pinManagerOverride ?: LocalAppContainer.current.pinSecurityManager
    val scope = rememberCoroutineScope()
    val view = LocalView.current

    var enteredPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var lastInteractionTime by remember { mutableLongStateOf(System.currentTimeMillis()) }

    /**
     * F-10: the ledger of guesses that have been auto-checked but not yet charged.
     *
     * The rule and the reasons live in [PinAttemptLedger]; this screen only reports what the
     * fingers did to it.
     */
    val attempts = remember { PinAttemptLedger() }

    suspend fun chargeAbandonedGuess(owed: Boolean) {
        if (!owed) return
        pinManager.recordAttempt(false)
        if (pinManager.isLockedOut()) {
            errorMessage = context.getString(
                R.string.pin_lockout_warning,
                pinManager.getLockoutRemainingSeconds()
            )
        }
    }

    /**
     * SEC-03: the one place a guess pending when this screen leaves composition gets charged, no
     * matter how it left.
     *
     * Back and the idle timeout used to charge it themselves via [scope], `rememberCoroutineScope()`
     * -- a scope this composable owns, which Compose cancels as PART of disposing it, so a charge
     * launched there races its own cancellation. The device's Home button/gesture reaches this
     * screen a third way: `MainActivity` re-delivers it as `homeRequests`, collected in the nav
     * graph, which calls `popBackStack("home", false)` directly -- disposing this screen without
     * calling [onNavigateBack] or firing [BackHandler] at all. Nothing charged the pending guess on
     * that path, so a 4-digit PIN could be walked for free: type four digits, read the verdict, go
     * Home, reopen.
     *
     * `onDispose` is Compose's one guarantee that runs for every way off this screen. Charging on
     * [pinManager]'s own scope -- not this composable's -- means the write is never racing the
     * disposal that triggered it: that scope belongs to the manager, which outlives the screen.
     * [PinAttemptLedger.onScreenLeft] is idempotent, so this is safe to run even when Back or the
     * timeout already resolved the pending guess; it is a no-op then.
     */
    DisposableEffect(Unit) {
        onDispose {
            if (attempts.onScreenLeft()) {
                pinManager.recordAbandonedAttempt()
            }
        }
    }

    BackHandler {
        onNavigateBack()
    }

    LaunchedEffect(lastInteractionTime) {
        delay(20000)
        onNavigateBack()
    }

    val pinErrorStr = stringResource(R.string.pin_error)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = PrimaryBlueLight,
                modifier = Modifier.size(48.dp)
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.admin_pin_title),
                color = TextPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )

            // T-214 (P-09): a wrong PIN or a lockout replaces the prompt in this same two-line slot.
            // Inserted as an extra line under the dots, the error pushed the whole keypad ~36 px
            // down mid-entry on small screens, and the next tap landed on another key.
            val error = errorMessage
            Text(
                text = error ?: stringResource(R.string.enter_pin_prompt),
                color = if (error != null) DangerRed else TextSecondary,
                fontSize = 16.sp,
                fontWeight = if (error != null) FontWeight.Bold else FontWeight.Normal,
                textAlign = TextAlign.Center,
                minLines = 2,
                maxLines = 2,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                repeat(6) { index ->
                    val isFilled = index < enteredPin.length
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(if (isFilled) PrimaryBlueLight else AppSurface)
                            .border(2.dp, if (isFilled) Color.White else TextSecondary, CircleShape)
                    )
                }
            }

        }

        Keypad3D(
            onDigitClick = { digit ->
                lastInteractionTime = System.currentTimeMillis()
                // A-10: digits are accepted during a lockout. Refusing them locked out the fixed
                // master PIN too, which checkPin accepts whatever the lockout says and which is
                // the last way back into a kiosk device. Any other PIN is still refused below.
                val lockedOut = pinManager.isLockedOut()

                if (enteredPin.length < 6) {
                    val newPin = enteredPin + digit
                    enteredPin = newPin
                    errorMessage = if (lockedOut) {
                        context.getString(R.string.pin_lockout_warning, pinManager.getLockoutRemainingSeconds())
                    } else {
                        null
                    }

                    if (newPin.length >= 4) {
                        attempts.onDigitAppended(newPin.length)
                        scope.launch {
                            // C-24: checkPin does NOT charge the rate limiter. This runs on every
                            // keystroke from the 4th digit on, so charging here meant a 6-digit PIN
                            // burned attempts on its own prefixes -- and once the counter hit the
                            // limit that PIN, and the master rescue PIN, could never be entered
                            // again. The attempt is charged below, only on a real submission.
                            val isValid = pinManager.checkPin(newPin)
                            if (isValid) {
                                attempts.onResolvedElsewhere()
                                pinManager.recordAttempt(true)
                                onPinSuccess()
                            } else if (newPin.length == 6) {
                                attempts.onResolvedElsewhere()
                                // Not charged while locked out: the lockout already refuses it.
                                if (!pinManager.isLockedOut()) pinManager.recordAttempt(false)
                                SeniorHaptics.reject(view)
                                if (pinManager.isLockedOut()) {
                                    val remaining = pinManager.getLockoutRemainingSeconds()
                                    errorMessage = context.getString(R.string.pin_lockout_warning, remaining)
                                } else {
                                    errorMessage = pinErrorStr
                                }
                                enteredPin = ""
                                lastInteractionTime = System.currentTimeMillis()
                            }
                            // Wrong and shorter than six digits: the user may still be typing a
                            // longer PIN, so the guess stays pending and is charged only if they
                            // cut the entry back instead of extending it.
                        }
                    }
                }
            },
            onDeleteClick = {
                lastInteractionTime = System.currentTimeMillis()
                if (enteredPin.isNotEmpty()) {
                    enteredPin = enteredPin.dropLast(1)
                    errorMessage = null
                    val owed = attempts.onEntryShortened()
                    scope.launch { chargeAbandonedGuess(owed) }
                }
            },
            onConfirmClick = if (enteredPin.length in 4..5) {
                {
                    lastInteractionTime = System.currentTimeMillis()
                    if (pinManager.isLockedOut()) {
                        val remaining = pinManager.getLockoutRemainingSeconds()
                        SeniorHaptics.reject(view)
                        errorMessage = context.getString(R.string.pin_lockout_warning, remaining)
                    } else {
                        scope.launch {
                            // verifyPin charges the attempt itself, so the pending one is the
                            // same guess and must not be counted twice.
                            attempts.onResolvedElsewhere()
                            val isValid = pinManager.verifyPin(enteredPin)
                            if (isValid) {
                                onPinSuccess()
                            } else {
                                SeniorHaptics.reject(view)
                                if (pinManager.isLockedOut()) {
                                    val remaining = pinManager.getLockoutRemainingSeconds()
                                    errorMessage = context.getString(R.string.pin_lockout_warning, remaining)
                                } else {
                                    errorMessage = pinErrorStr
                                }
                                enteredPin = ""
                                lastInteractionTime = System.currentTimeMillis()
                            }
                        }
                    }
                }
            } else null,
            confirmButtonText = if (enteredPin.length in 4..5) stringResource(R.string.common_ok) else null,
            showCallButton = false,
            digitsOnly = true
        )
    }
}
