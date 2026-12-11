package org.calmaphone.app.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.calmaphone.app.R
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.LocalAppPalette
import org.calmaphone.app.core.theme.Radius
import org.calmaphone.app.core.theme.Spacing
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSize
import org.calmaphone.app.core.theme.TouchTarget

/**
 * The shared senior surfaces (D-07).
 *
 * Every screen here is a variation on the same three things: a raised card, a fixed back bar at
 * the bottom, and a full-bleed background. They were written out longhand on each screen, which is
 * why the restyle could not simply be applied -- there was no single place to apply it to, and the
 * copies had already drifted. The back bar in `MainActivity` and `CameraActivity` was a
 * line-for-line duplicate with nothing keeping the two in step.
 */

/**
 * The unified back button that closes every non-Home screen.
 *
 * Fixed height by design: the bar takes the same space on every screen, so content above it does
 * not shift as the user moves between them.
 */
@Composable
fun SeniorBackBar(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = stringResource(R.string.back_to_home)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(TouchTarget.bottomBar)
            .background(AppBackground)
            // S-21: no navigation-bar inset here. Both hosts (the nav graph and CameraActivity)
            // already pad their content by it; applied again inside this fixed height, a visible
            // navigation bar squeezed the VOLVER button to about 24 dp.
            .padding(horizontal = Spacing.screenEdge, vertical = 6.dp)
    ) {
        Elevated3DButton(
            onClick = onBack,
            style = Button3DStyle.Surface,
            height = TouchTarget.comfortable,
            shape = RoundedCornerShape(Radius.card),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = null,
                tint = TextPrimary,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label.uppercase(),
                color = TextPrimary,
                fontSize = TextSize.label,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * A unified modern card aligning with Home screen feed cards.
 *
 * Flat surface with subtle border, eliminating heavy drop-shadow slabs and bevels.
 */
@Composable
fun SeniorCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    height: Dp? = null,
    shape: Shape = RoundedCornerShape(Radius.card),
    contentAlignment: Alignment = Alignment.CenterStart,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = LocalAppPalette.current.isDark
    val cardBorder = if (isDark) Color(0x22FFFFFF) else Color(0x18000000)

    val outer = modifier
        .fillMaxWidth()
        .let { if (onClick != null) it.seniorClickable(enabled = enabled, onClick = onClick) else it }
        .clip(shape)
        .background(AppSurface)
        .border(1.dp, cardBorder, shape)
        .let { if (height != null) it.height(height) else it }
        .padding(horizontal = Spacing.grid, vertical = Spacing.sm)

    Box(
        modifier = outer,
        contentAlignment = contentAlignment,
        content = content
    )
}

