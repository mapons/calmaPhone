package org.calmaphone.app.core.designsystem

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * D-07: the shared senior surfaces behave the way the screens migrating onto them expect.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SeniorComponentsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun tile(holdMillis: Long?, onClick: () -> Unit) {
        composeRule.setContent {
            SeniorTile(
                icon = Icons.Default.Call,
                label = "Llamar",
                onClick = onClick,
                tileHeight = 120.dp,
                background = Color.DarkGray,
                iconTint = Color.White,
                iconBackground = Color.Blue,
                labelColor = Color.White,
                circleSize = 52.dp,
                iconSize = 30.dp,
                holdMillis = holdMillis
            )
        }
    }

    @Test
    fun aPlainTileActivatesOnTap() {
        var clicks = 0
        tile(holdMillis = null) { clicks++ }

        composeRule.onNodeWithText("Llamar").performTouchInput {
            down(center)
            up()
        }
        composeRule.waitForIdle()

        assertThat(clicks).isEqualTo(1)
    }

    /**
     * The tile keeps `seniorClickable`'s drag tolerance: a finger that slides off the tile before
     * lifting still counts. That tolerance is the reason the Home grid belongs on this component
     * rather than on a bare `clickable` (L-01, D-01).
     */
    @Test
    fun aPlainTileToleratesTheFingerSlidingOff() {
        var clicks = 0
        tile(holdMillis = null) { clicks++ }

        composeRule.onNodeWithText("Llamar").performTouchInput {
            down(center)
            moveTo(androidx.compose.ui.geometry.Offset(center.x + 300f, center.y + 300f))
            up()
        }
        composeRule.waitForIdle()

        assertThat(clicks).isEqualTo(1)
    }

    /** A gated tile is the SOS case: a tap must do nothing at all. */
    @Test
    fun aGatedTileIgnoresATap() {
        var clicks = 0
        tile(holdMillis = 2_000L) { clicks++ }

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("Llamar").performTouchInput {
            down(center)
            up()
        }
        composeRule.mainClock.advanceTimeBy(5_000)
        composeRule.waitForIdle()

        assertThat(clicks).isEqualTo(0)
    }

    @Test
    fun aGatedTileActivatesOnASustainedPress() {
        var clicks = 0
        tile(holdMillis = 2_000L) { clicks++ }

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("Llamar").performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(2_400)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Llamar").performTouchInput { up() }
        composeRule.waitForIdle()

        assertThat(clicks).isEqualTo(1)
    }

    @Test
    fun theDialogShowsBothActionsAndReportsWhichWasPressed() {
        var confirmed = 0
        var dismissed = 0
        composeRule.setContent {
            SeniorDialog(
                title = "Apagar",
                message = "El teléfono se apagará",
                confirmLabel = "APAGAR",
                dismissLabel = "CANCELAR",
                onConfirm = { confirmed++ },
                onDismiss = { dismissed++ }
            )
        }

        composeRule.onNodeWithText("Apagar").assertIsDisplayed()
        composeRule.onNodeWithText("CANCELAR").performTouchInput {
            down(center)
            up()
        }
        composeRule.waitForIdle()

        assertThat(dismissed).isEqualTo(1)
        assertThat(confirmed).isEqualTo(0)
    }

    /** A dialog with no dismiss label offers exactly one way out, and it is the confirm button. */
    @Test
    fun theDialogCanOfferASingleAction() {
        var confirmed = 0
        composeRule.setContent {
            SeniorDialog(
                title = "Sin cobertura",
                message = "No hay red",
                confirmLabel = "ENTENDIDO",
                onConfirm = { confirmed++ },
                onDismiss = {}
            )
        }

        composeRule.onNodeWithText("ENTENDIDO").performTouchInput {
            down(center)
            up()
        }
        composeRule.waitForIdle()

        assertThat(confirmed).isEqualTo(1)
    }
}
