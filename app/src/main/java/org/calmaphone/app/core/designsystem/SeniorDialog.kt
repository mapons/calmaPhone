package org.calmaphone.app.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.Radius
import org.calmaphone.app.core.theme.Spacing
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.TextSize
import org.calmaphone.app.core.theme.TouchTarget

/**
 * The dialog every senior-facing question uses (D-07).
 *
 * Home asked its questions through Material `AlertDialog`, whose buttons are text links at 14sp
 * with no 3D affordance -- on a screen where every other control is a 64dp raised button. The two
 * do not merely look different: a text link is the hardest thing on the phone for an unsteady
 * finger to hit, and it appears at the exact moment the app is asking for a decision.
 *
 * [confirmLabel] and [dismissLabel] come from the caller because they come from resources; nothing
 * user-facing is spelled here.
 */
@Composable
fun SeniorDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    dismissLabel: String? = null,
    confirmStyle: Button3DStyle = Button3DStyle.Primary,
    dismissible: Boolean = true
) {
    Dialog(
        onDismissRequest = { if (dismissible) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = dismissible,
            dismissOnClickOutside = dismissible
        )
    ) {
        HideSystemBarsInDialog()
        Column(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radius.sheet))
                .background(AppSurface)
                .padding(Spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                color = TextPrimary,
                fontSize = TextSize.title,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(Spacing.md))

            Text(
                text = message,
                color = TextSecondary,
                fontSize = TextSize.body,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(Spacing.xl))

            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                Elevated3DButton(
                    onClick = onConfirm,
                    style = confirmStyle,
                    height = TouchTarget.comfortable,
                    shape = RoundedCornerShape(Radius.button),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = confirmLabel,
                        color = Color.White,
                        fontSize = TextSize.label,
                        fontWeight = FontWeight.Black
                    )
                }

                // Stacked, not side by side: two buttons in a row halve the width of each, and
                // the destructive one is then the same size as the safe one. Vertical order also
                // reads as an order of preference, which side-by-side does not.
                if (dismissLabel != null) {
                    Elevated3DButton(
                        onClick = onDismiss,
                        style = Button3DStyle.Surface,
                        height = TouchTarget.comfortable,
                        shape = RoundedCornerShape(Radius.button),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = dismissLabel,
                            fontSize = TextSize.label,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

/**
 * A senior dialog that asks the user to pick one of several options.
 *
 * Each option is a full-width 64dp button, not a list row: the question only appears when the app
 * needs a decision, and that is the worst moment to offer a small target.
 */
@Composable
fun SeniorOptionsDialog(
    title: String,
    message: String,
    options: List<SeniorDialogOption>,
    dismissLabel: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Dialog(onDismissRequest = onDismiss) {
        HideSystemBarsInDialog()
        Column(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radius.sheet))
                .background(AppSurface)
                .padding(Spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                color = TextPrimary,
                fontSize = TextSize.title,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(Spacing.md))

            Text(
                text = message,
                color = TextSecondary,
                fontSize = TextSize.body,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(Spacing.xl))

            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                options.forEach { option ->
                    Elevated3DButton(
                        onClick = option.onSelect,
                        style = option.style,
                        height = TouchTarget.comfortable,
                        shape = RoundedCornerShape(Radius.button),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = option.label,
                            fontSize = TextSize.label,
                            fontWeight = FontWeight.Black
                        )
                    }
                }

                Elevated3DButton(
                    onClick = onDismiss,
                    style = Button3DStyle.Surface,
                    height = TouchTarget.comfortable,
                    shape = RoundedCornerShape(Radius.button),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = dismissLabel,
                        fontSize = TextSize.label,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/** One choice in a [SeniorOptionsDialog]. */
data class SeniorDialogOption(
    val label: String,
    val style: Button3DStyle = Button3DStyle.Primary,
    val onSelect: () -> Unit
)
