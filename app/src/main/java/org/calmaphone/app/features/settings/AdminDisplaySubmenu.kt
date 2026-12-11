package org.calmaphone.app.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.Slider
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.designsystem.scrollIndicatorColumn
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.PrimaryBlue
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber
import org.calmaphone.app.core.policy.HomeLayout
import org.calmaphone.app.features.settings.components.AdminSwitchRow

@Composable
fun AdminDisplaySubmenu(
    is24HourFormat: Boolean,
    onToggle24Hour: (Boolean) -> Unit,
    isDarkTheme: Boolean,
    onToggleDarkTheme: (Boolean) -> Unit,
    isAutoBrightness: Boolean,
    onToggleAutoBrightness: (Boolean) -> Unit,
    brightnessLevel: Float,
    onBrightnessChange: (Float) -> Unit,
    homeColumns: Int,
    onHomeColumnsChange: (Int) -> Unit,
    onRequestActivationFlow: (String) -> Unit
) {
    // T-303: the same scroll pattern as the other submenus. Without it the last card (the 24-hour
    // clock) sat below the screen edge on a small phone or at a large font scale, out of reach.
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .scrollIndicatorColumn(scrollState)
            .verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Home screen buttons per row
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(AppSurface)
                .border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.display_columns_row_title), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = stringResource(R.string.display_columns_row_desc),
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HomeLayout.VALID_COLUMNS.forEach { columns ->
                        Elevated3DButton(
                            onClick = { onHomeColumnsChange(columns) },
                            style = if (homeColumns == columns) Button3DStyle.Success else Button3DStyle.Surface,
                            height = 64.dp,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            Text(
                                text = columns.toString(),
                                color = if (homeColumns == columns) Color.White else TextPrimary,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Black,
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (homeColumns == columns) stringResource(R.string.status_active) else stringResource(R.string.display_per_row),
                                color = if (homeColumns == columns) Color.White else TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Screen brightness
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(AppSurface)
                .border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.display_brightness_title),
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                AdminSwitchRow(
                    title = stringResource(R.string.display_auto_brightness_title),
                    description = stringResource(R.string.display_brightness_auto_desc),
                    checked = isAutoBrightness,
                    onCheckedChange = onToggleAutoBrightness
                )

                if (!isAutoBrightness) {
                    // X-10: the slider drives a local draft while the finger is down and only
                    // persists on release. onValueChange fires on every touch-move frame, and it
                    // used to call straight through to a DataStore write -- dozens of disk
                    // transactions per drag, which stutters badly on the eMMC storage these
                    // phones ship with. The percentage label still tracks the finger.
                    var draftBrightness by remember { mutableStateOf<Float?>(null) }
                    val shownBrightness = draftBrightness ?: brightnessLevel.coerceIn(0.15f, 1f)
                    Text(
                        text = stringResource(R.string.display_brightness_level_value, (shownBrightness * 100).toInt()),
                        color = PrimaryBlueLight,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Slider(
                        value = shownBrightness,
                        onValueChange = { draftBrightness = it.coerceIn(0.15f, 1f) },
                        onValueChangeFinished = { draftBrightness?.let(onBrightnessChange) },
                        valueRange = 0.15f..1f
                    )
                    Text(
                        text = stringResource(R.string.display_brightness_manual_desc),
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        }

        // Light / Dark theme selector
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(AppSurface)
                .border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
                .padding(16.dp)
        ) {
            AdminSwitchRow(
                title = stringResource(R.string.display_dark_theme_title),
                description = if (isDarkTheme) {
                    stringResource(R.string.settings_display_dark_theme_active)
                } else {
                    stringResource(R.string.settings_display_light_theme_active)
                },
                icon = if (isDarkTheme) Icons.Default.DarkMode else Icons.Default.LightMode,
                iconTint = if (isDarkTheme) PrimaryBlueLight else WarningAmber,
                checked = isDarkTheme,
                onCheckedChange = onToggleDarkTheme,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = PrimaryBlue,
                    uncheckedThumbColor = TextSecondary,
                    uncheckedTrackColor = AppSurfaceVariant
                )
            )
        }

        // 24-hour clock
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(AppSurface)
                .border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
                .padding(16.dp)
        ) {
            AdminSwitchRow(
                title = stringResource(R.string.display_24h_title),
                description = if (is24HourFormat) {
                    stringResource(R.string.settings_display_24h_active)
                } else {
                    stringResource(R.string.settings_display_12h_active)
                },
                icon = Icons.Default.AccessTime,
                iconTint = WarningAmber,
                checked = is24HourFormat,
                onCheckedChange = onToggle24Hour,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = WarningAmber,
                    uncheckedTrackColor = AppSurfaceVariant
                )
            )
        }

        Spacer(modifier = Modifier.height(20.dp))
    }
}
