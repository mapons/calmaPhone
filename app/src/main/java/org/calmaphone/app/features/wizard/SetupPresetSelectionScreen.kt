package org.calmaphone.app.features.wizard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import org.calmaphone.app.core.contracts.IPinSecurityManager
import org.calmaphone.app.core.policy.features.IFeatureStateManager
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.scrollIndicatorColumn
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.SuccessGreenLight
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber
import kotlinx.coroutines.launch

/**
 * Preliminary step for Setup Wizard offering 3 simplified initial presets:
 *
 * 1. Simple Phone: Calls-only, no external apps, maximum notification blockage, contacts, phone, dialer,
 *    identity screen and pinned mode.
 * 2. Medium Phone: Photo camera, gallery, WhatsApp, maps, and external apps.
 * 3. Custom: Allows choosing any option granularly in the permissions screen.
 */
@Composable
fun SetupPresetSelectionScreen(
    onPresetSelected: (SetupPreset) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    pinManager: IPinSecurityManager? = null,
    stateManager: IFeatureStateManager? = null,
    store: SettingsStore? = null
) {
    val container = LocalAppContainer.current
    val effectivePinManager = pinManager ?: container.pinSecurityManager
    val effectiveStateManager = stateManager ?: container.featureStateManager
    val effectiveStore = store ?: container.settingsStore
    val scope = rememberCoroutineScope()

    var isApplyingPreset by remember { mutableStateOf(false) }

    fun handlePresetSelection(preset: SetupPreset) {
        if (isApplyingPreset) return
        isApplyingPreset = true
        scope.launch {
            try {
                applySetupPreset(preset, effectiveStore, effectiveStateManager, effectivePinManager)
            } finally {
                onPresetSelected(preset)
                isApplyingPreset = false
            }
        }
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppBackground)
            .padding(16.dp)
    ) {
        // Screen Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onNavigateBack,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = TextPrimary
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(
                    text = stringResource(R.string.preset_selection_title),
                    color = TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = stringResource(R.string.wizard_apps_subtitle),
                    color = TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = stringResource(R.string.preset_selection_desc),
            color = TextSecondary,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Preset Cards List in Box with scroll hint
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .scrollIndicatorColumn(scrollState, color = Color(0xFFFFFFFF), trackColor = Color(0x33FFFFFF))
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Simple Phone
                PresetOptionCard(
                    title = stringResource(R.string.preset_simple_title),
                    subtitle = stringResource(R.string.preset_simple_subtitle),
                    description = stringResource(R.string.preset_simple_desc),
                    icon = Icons.Default.Call,
                    accentColor = SuccessGreen,
                    tags = listOf(
                        stringResource(R.string.preset_simple_tag_calls),
                        stringResource(R.string.preset_simple_tag_contacts),
                        stringResource(R.string.preset_simple_tag_pinned),
                        stringResource(R.string.preset_simple_tag_no_ext),
                        stringResource(R.string.preset_simple_tag_sound_safe)
                    ),
                    onClick = { handlePresetSelection(SetupPreset.SIMPLE) }
                )

                // 2. Medium Phone
                PresetOptionCard(
                    title = stringResource(R.string.preset_medium_title),
                    subtitle = stringResource(R.string.preset_medium_subtitle),
                    description = stringResource(R.string.preset_medium_desc),
                    icon = Icons.Default.PhotoCamera,
                    accentColor = PrimaryBlueLight,
                    tags = listOf(
                        stringResource(R.string.preset_medium_tag_calls),
                        stringResource(R.string.preset_medium_tag_photos),
                        stringResource(R.string.preset_medium_tag_wa),
                        stringResource(R.string.preset_medium_tag_maps),
                        stringResource(R.string.preset_medium_tag_ext)
                    ),
                    onClick = { handlePresetSelection(SetupPreset.MEDIUM) }
                )

                // 3. Custom
                PresetOptionCard(
                    title = stringResource(R.string.preset_custom_title),
                    subtitle = stringResource(R.string.preset_custom_subtitle),
                    description = stringResource(R.string.preset_custom_desc),
                    icon = Icons.Default.Tune,
                    accentColor = WarningAmber,
                    tags = listOf(
                        stringResource(R.string.preset_custom_tag_all),
                        stringResource(R.string.preset_custom_tag_manual)
                    ),
                    onClick = { handlePresetSelection(SetupPreset.CUSTOM) }
                )

                Spacer(modifier = Modifier.height(16.dp))
            }

            if (scrollState.canScrollForward) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 4.dp)
                        .clip(CircleShape)
                        .background(Color(0xE61E293B))
                        .border(1.dp, Color(0x55FFFFFF), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.scroll_more_below),
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PresetOptionCard(
    title: String,
    subtitle: String,
    description: String,
    icon: ImageVector,
    accentColor: Color,
    tags: List<String>,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(AppSurface)
            .border(1.5.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
            .semantics(mergeDescendants = true) {}
            .clickable(role = Role.Button, onClick = onClick)
            .padding(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(accentColor.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column {
                        Text(
                            text = title,
                            color = TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Black
                        )
                        Text(
                            text = subtitle,
                            color = accentColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Text(
                text = description,
                color = TextSecondary,
                fontSize = 13.sp,
                lineHeight = 17.sp
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                tags.forEach { tag ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x1AFFFFFF))
                            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = tag,
                            color = TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
