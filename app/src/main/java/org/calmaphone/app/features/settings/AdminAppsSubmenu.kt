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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.R
import org.calmaphone.app.core.contracts.IPinSecurityManager
import org.calmaphone.app.core.data.AppDrawerItem
import org.calmaphone.app.core.designsystem.scrollIndicator
import org.calmaphone.app.core.policy.HomeLayout
import org.calmaphone.app.core.policy.HomeTiles
import org.calmaphone.app.core.policy.SosPolicy
import org.calmaphone.app.core.policy.features.model.FeatureToggleResult
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber
import kotlinx.coroutines.launch

@Composable
fun AdminAppsSubmenu(
    pinManager: IPinSecurityManager,
    onRequestActivationFlow: (String) -> Unit
) {
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val stateManager = container.featureStateManager

    val featureStates by stateManager.featureStatesFlow.collectAsState()

    var installedApps by remember { mutableStateOf<List<AppDrawerItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    val visibleApps by pinManager.visibleApps.collectAsState(initial = emptySet<String>())
    val favoriteApps by pinManager.favoriteApps.collectAsState(initial = emptyList<String>())
    val columns by pinManager.homeColumns.collectAsState(initial = HomeLayout.DEFAULT_COLUMNS)
    val isExternalAppsEnabled by pinManager.isExternalAppsEnabled.collectAsState(initial = false)
    val isPinningEnabled by pinManager.isPinningEnabled.collectAsState(initial = false)

    LaunchedEffect(Unit) {
        installedApps = container.installedAppsRepository.getInstalledApps()
        isLoading = false
    }

    val identityContactsJson by pinManager.userIdentityContactsJson.collectAsState(initial = "[]")
    val sosButtonEnabled by pinManager.isSosButtonEnabled.collectAsState(initial = true)
    val hasEmergencyContact = remember(sosButtonEnabled, identityContactsJson) {
        SosPolicy.targetFromJson(sosButtonEnabled, identityContactsJson) != null
    }

    // How many starred apps the Home grid can actually show.
    //
    // This asked HomeLayout.maxFavorites, which counts three fixed tiles. The grid renders up to
    // eight built-ins plus the drawer and SOS, so the figure printed below promised slots that did
    // not exist -- the caregiver starred an app, the star lit up, and nothing appeared on Home.
    // It comes from the same policy the grid splits with now.
    val tileFlags = HomeTiles.Flags(
        phone = featureStates[HomeTiles.FeatureIds.PHONE]?.isEnabled ?: true,
        calmaWa = featureStates[HomeTiles.FeatureIds.CALMA_WA]?.isEnabled ?: true,
        sms = featureStates[HomeTiles.FeatureIds.SMS]?.isEnabled ?: true,
        camera = featureStates[HomeTiles.FeatureIds.CAMERA]?.isEnabled ?: true,
        gallery = featureStates[HomeTiles.FeatureIds.GALLERY]?.isEnabled == true,
        contacts = featureStates[HomeTiles.FeatureIds.CONTACTS]?.isEnabled == true,
        identity = featureStates[HomeTiles.FeatureIds.IDENTITY]?.isEnabled == true,
        map = featureStates[HomeTiles.FeatureIds.MAP]?.isEnabled == true,
        sos = hasEmergencyContact
    )
    val favoriteQuota = HomeTiles.favouriteCapacity(
        flags = tileFlags,
        columns = columns,
        drawerEnabled = isExternalAppsEnabled
    )
    val listState = rememberLazyListState()

    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize().scrollIndicator(listState)
    ) {
        // Master switch for external apps
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(AppSurface)
                    .border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(16.dp))
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.security_external_apps_title),
                            color = if (isPinningEnabled) TextSecondary else TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = when {
                                isPinningEnabled -> stringResource(R.string.security_external_apps_disabled_by_pinning)
                                isExternalAppsEnabled -> stringResource(R.string.security_external_apps_allowed)
                                else -> stringResource(R.string.security_external_apps_disallowed)
                            },
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = isExternalAppsEnabled,
                        enabled = !isPinningEnabled,
                        onCheckedChange = { enabled -> scope.launch { pinManager.setExternalAppsEnabled(enabled) } },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = SuccessGreen)
                    )
                }
            }
        }

        // External Apps header & info card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(AppSurfaceVariant)
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(16.dp))
                    .padding(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.apps_external_title),
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.apps_favourite_hint, favoriteQuota),
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                    Text(
                        text = stringResource(R.string.apps_selection_summary, visibleApps.size, favoriteApps.size, favoriteQuota),
                        color = if (favoriteApps.size > favoriteQuota) WarningAmber else SuccessGreen,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // The selection below does nothing while the master switch above is off, and the switch is
        // itself forced off by screen pinning. Without this the caregiver ticks apps, the ticks
        // persist, and neither Home nor the drawer ever shows them -- with the only clue being a
        // greyed switch further up the screen.
        if (!isExternalAppsEnabled) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(AppSurfaceVariant)
                        .border(1.5.dp, WarningAmber.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                        .padding(14.dp)
                ) {
                    Text(
                        text = stringResource(
                            if (isPinningEnabled) R.string.apps_selection_blocked_by_pinning
                            else R.string.apps_selection_needs_external_apps
                        ),
                        color = WarningAmber,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (isLoading) {
            item {
                Text(stringResource(R.string.apps_loading_installed), color = TextSecondary, fontSize = 14.sp)
            }
        }

        items(installedApps, key = { it.packageName }) { appItem ->
            val isVisible = appItem.packageName in visibleApps
            val isFavorite = appItem.packageName in favoriteApps

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AppSurface)
                    .border(
                        1.dp,
                        if (isFavorite) WarningAmber.copy(alpha = 0.6f) else Color(0x22FFFFFF),
                        RoundedCornerShape(14.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = {
                            scope.launch {
                                if (isFavorite) {
                                    pinManager.setFavoriteApps(favoriteApps.filter { it != appItem.packageName })
                                } else {
                                    if (favoriteApps.size < favoriteQuota) {
                                        pinManager.setFavoriteApps(favoriteApps + appItem.packageName)
                                    }
                                }
                            }
                        },
                        enabled = isVisible && isExternalAppsEnabled,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                            contentDescription = stringResource(R.string.contact_favourite),
                            tint = when {
                                !isVisible -> Color(0x33FFFFFF)
                                isFavorite -> WarningAmber
                                else -> TextSecondary
                            },
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(AppSurfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        val icon = appItem.icon ?: container.installedAppsRepository.loadIcon(appItem.packageName)
                        if (icon != null) {
                            AsyncImage(
                                model = icon,
                                contentDescription = appItem.label,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = appItem.label,
                            color = if (isVisible) TextPrimary else TextSecondary,
                            fontSize = 14.sp,
                            fontWeight = if (isVisible) FontWeight.Bold else FontWeight.Normal
                        )
                    }

                    Checkbox(
                        checked = isVisible,
                        enabled = isExternalAppsEnabled,
                        onCheckedChange = { checked ->
                            scope.launch {
                                if (checked) {
                                    pinManager.setVisibleApps(visibleApps + appItem.packageName)
                                } else {
                                    pinManager.setVisibleApps(visibleApps.filter { it != appItem.packageName }.toSet())
                                    pinManager.setFavoriteApps(favoriteApps.filter { it != appItem.packageName })
                                }
                            }
                        },
                        colors = CheckboxDefaults.colors(
                            checkedColor = PrimaryBlueLight,
                            uncheckedColor = TextSecondary
                        )
                    )
                }
            }
        }
    }
}


