package org.calmaphone.app.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.designsystem.scrollIndicatorColumn
import org.calmaphone.app.core.sensors.WakeSensorService
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary

@Composable
fun AdminSensorsSubmenu(
    waveToWake: Boolean,
    liftToWake: Boolean,
    pocketProtection: Boolean,
    onWaveChanged: (Boolean) -> Unit,
    onLiftChanged: (Boolean) -> Unit,
    onPocketChanged: (Boolean) -> Unit,
    onNavigateToSensorTest: () -> Unit
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .scrollIndicatorColumn(scrollState)
            .verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(AppSurface)
                .border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.sensors_battery_title),
                    color = TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.sensors_battery_desc),
                    color = TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(AppSurface)
                .border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (WakeSensorService.LIFT_TO_WAKE_AVAILABLE) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.sensors_lift_title), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(stringResource(R.string.sensors_lift_desc), color = TextSecondary, fontSize = 12.sp)
                        }
                        Switch(
                            checked = liftToWake,
                            onCheckedChange = onLiftChanged,
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = PrimaryBlueLight)
                        )
                    }
                }

                // 2. Hand Wave
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.sensors_wave_title), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.sensors_wave_desc), color = TextSecondary, fontSize = 12.sp)
                    }
                    Switch(
                        checked = waveToWake,
                        onCheckedChange = onWaveChanged,
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = PrimaryBlueLight)
                    )
                }

                // 3. Pocket Protection
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.sensors_pocket_title), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.sensors_pocket_desc), color = TextSecondary, fontSize = 12.sp)
                    }
                    Switch(
                        checked = pocketProtection,
                        onCheckedChange = onPocketChanged,
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = SuccessGreen)
                    )
                }
            }
        }

        // Interactive Sensor Test
        Elevated3DButton(
            onClick = onNavigateToSensorTest,
            style = Button3DStyle.Primary,
            height = 54.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Sensors, null, tint = Color.White, modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.sensors_test_action), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Black)
        }
    }
}
