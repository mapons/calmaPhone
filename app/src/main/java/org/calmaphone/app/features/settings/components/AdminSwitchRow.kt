package org.calmaphone.app.features.settings.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.TextSize

/**
 * T-303: the one switch row of the admin submenus. A title, an optional description underneath,
 * an optional leading icon and the [Switch] at the end. The new submenus (T-310..T-313) use it for
 * every on/off setting instead of hand-writing the row.
 *
 * - The whole row is the toggle: one target as wide as the card, and one TalkBack node that reads
 *   the title, the description and the state together. The [Switch] only shows the state.
 * - Line heights are explicit and relative to each text's own size. A hand-written row inherits
 *   the theme's `bodyLarge` line height (a fixed 26sp), which spaced a wrapped 13sp description
 *   like double-spaced body text.
 * - Sizes are the caregiver floors from [TextSize]: these screens are read by the caregiver.
 *
 * @param description shown under the title when not null; wraps freely.
 * @param icon optional leading icon, tinted with [iconTint].
 * @param colors the [Switch] colours; the default is the Material switch of the app theme.
 */
@Composable
fun AdminSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = PrimaryBlueLight,
    enabled: Boolean = true,
    colors: SwitchColors = SwitchDefaults.colors()
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange
            ),
        horizontalArrangement = Arrangement.spacedBy(AdminSwitchRowDefaults.Gap),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(AdminSwitchRowDefaults.IconSize)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(AdminSwitchRowDefaults.TextGap)
        ) {
            Text(
                text = title,
                color = TextPrimary,
                fontSize = TextSize.caregiverFloor,
                fontWeight = FontWeight.Bold,
                lineHeight = AdminSwitchRowDefaults.TitleLineHeight
            )
            if (description != null) {
                Text(
                    text = description,
                    color = TextSecondary,
                    fontSize = TextSize.MINIMUM_CAREGIVER,
                    fontWeight = FontWeight.Medium,
                    lineHeight = AdminSwitchRowDefaults.DescriptionLineHeight
                )
            }
        }
        // Display only: the row above owns the click, so the state is announced once.
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = colors
        )
    }
}

/** T-303: the measurements of [AdminSwitchRow]. */
object AdminSwitchRowDefaults {
    val IconSize = 30.dp
    val Gap = 12.dp
    val TextGap = 2.dp

    /** Relative to the title's own font size, so a wrapped title stays compact. */
    val TitleLineHeight = 1.2.em

    /** Relative to the description's own font size. */
    val DescriptionLineHeight = 1.25.em
}
