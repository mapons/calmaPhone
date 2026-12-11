package org.calmaphone.app.features.appdrawer

import android.app.Activity
import android.content.Intent
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import org.calmaphone.app.core.theme.TextSize
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import org.calmaphone.app.core.admin.KioskGate
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.R
import org.calmaphone.app.core.data.AppDrawerItem
import org.calmaphone.app.core.designsystem.seniorClickable
import org.calmaphone.app.core.designsystem.scrollIndicatorGrid
import org.calmaphone.app.core.designsystem.HomeTileSpecs
import org.calmaphone.app.core.policy.HomeTiles
import org.calmaphone.app.core.policy.SosPolicy
import org.calmaphone.app.core.policy.TileSplit
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Place
import org.calmaphone.app.core.policy.HomeLayout
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.BevelBorder

/**
 * @param onlyAllowedApps true when opened from the senior Home screen (only displays
 *   permitted apps overflowing from the main home grid). False when opened from Admin
 *   Settings (shows all installed apps on device).
 */
@Composable
fun AppDrawerScreen(
    onNavigateBack: () -> Unit = {},
    onlyAllowedApps: Boolean = false,
    /**
     * What to do when a built-in tile that overflowed from the Home grid is tapped here, keyed by
     * [HomeTiles] identifier. Supplied by the NavHost, which owns the navigation actions.
     */
    builtinActions: Map<String, () -> Unit> = emptyMap(),
    appsOverride: List<AppDrawerItem>? = null
) {
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val pinSecurityManager = container.pinSecurityManager
    val featureStateManager = container.featureStateManager
    var installedApps by remember { mutableStateOf<List<AppDrawerItem>>(appsOverride ?: emptyList()) }
    var blockedAppLabelDuringCall by remember { mutableStateOf<String?>(null) }
    val visibleApps by pinSecurityManager.visibleApps.collectAsStateWithLifecycle(initialValue = emptySet())
    val favoriteApps by pinSecurityManager.favoriteApps.collectAsStateWithLifecycle(initialValue = emptyList())
    val homeColumns by pinSecurityManager.homeColumns.collectAsStateWithLifecycle(
        initialValue = HomeLayout.DEFAULT_COLUMNS
    )

    val featureStates by featureStateManager.featureStatesFlow.collectAsStateWithLifecycle()
    val identityContactsJson by pinSecurityManager.userIdentityContactsJson.collectAsStateWithLifecycle(initialValue = "[]")
    val sosButtonEnabled by pinSecurityManager.isSosButtonEnabled.collectAsStateWithLifecycle(initialValue = true)
    val hasEmergencyContact = remember(sosButtonEnabled, identityContactsJson) {
        SosPolicy.targetFromJson(sosButtonEnabled, identityContactsJson) != null
    }

    // C-07: the drawer is where everything that did not fit on the Home grid lives, so it derives
    // the split with the SAME pure policy the grid uses. Deriving it twice from one function is
    // deliberate: when the two screens computed capacity independently, they disagreed and the
    // grid pushed the Phone tile off the bottom of the screen.
    val tileSplit: TileSplit? = remember(onlyAllowedApps, installedApps, visibleApps, favoriteApps, featureStates, hasEmergencyContact, homeColumns) {
        if (!onlyAllowedApps) null else {
            val visibleInstalled = installedApps.filter { it.packageName in visibleApps }
            val orderedFavourites = favoriteApps.filter { pkg -> visibleInstalled.any { it.packageName == pkg } }
            val flags = HomeTiles.Flags(
                phone = featureStates[HomeTiles.FeatureIds.PHONE]?.isEnabled ?: true,
                calmaWa = featureStates[HomeTiles.FeatureIds.CALMA_WA]?.isEnabled ?: true,
                sms = featureStates[HomeTiles.FeatureIds.SMS]?.isEnabled ?: true,
                camera = featureStates[HomeTiles.FeatureIds.CAMERA]?.isEnabled ?: true,
                gallery = featureStates[HomeTiles.FeatureIds.GALLERY]?.isEnabled == true,
                contacts = featureStates[HomeTiles.FeatureIds.CONTACTS]?.isEnabled == true,
                identity = featureStates[HomeTiles.FeatureIds.IDENTITY]?.isEnabled == true,
                map = featureStates[HomeTiles.FeatureIds.MAP]?.isEnabled == true,
                // U-13: SOS renders when an emergency contact is configured, so the drawer must
                // derive it the same way the grid does or the two disagree about capacity.
                sos = hasEmergencyContact
            )
            HomeTiles.split(
                ordered = HomeTiles.orderedKeys(flags, orderedFavourites),
                columns = homeColumns,
                drawerEnabled = true
            )
        }
    }
    val overflowKeys: List<String> = tileSplit?.inDrawer ?: emptyList()

    val displayedApps = remember(tileSplit, installedApps) {
        if (tileSplit == null) {
            installedApps
        } else {
            // Everything the caregiver made visible that the Home grid is not already showing.
            //
            // This used to keep only the packages [HomeTiles.split] reported as overflow, and split
            // only ever sees FAVOURITES -- orderedKeys takes favouritePackages and nothing else. An
            // app the caregiver ticked without starring was therefore in visible_apps, was resolved
            // into installedApps, and then appeared nowhere at all: not on Home, because it is not a
            // favourite, and not here, because it never entered the split. The drawer is where
            // everything that is not on the grid lives, so that is what it lists.
            val onGridPackages = tileSplit.onGrid.mapNotNull { HomeTiles.packageOf(it) }.toSet()
            installedApps.filter { it.packageName !in onGridPackages }
        }
    }

    // Built-in tiles that overflowed, rendered alongside the apps.
    val overflowBuiltins: List<BuiltinDrawerEntry> = overflowKeys
        .mapNotNull { key -> builtinEntryFor(key, builtinActions[key]) }

    // One list, sorted alphabetically, so a built-in that moved here is found the same way as any
    // other app rather than being tucked into a separate section the senior has to learn about.
    val entries: List<DrawerEntry> = remember(displayedApps, overflowBuiltins) {
        val builtins = overflowBuiltins.map { DrawerEntry.Builtin(it) }
        val apps = displayedApps.map { DrawerEntry.App(it) }
        (builtins + apps)
    }
    val sortedEntries = entries.map { it to it.labelOf(context) }
        .sortedBy { (_, label) -> label.lowercase() }
        .map { (entry, _) -> entry }

    BackHandler {
        onNavigateBack()
    }

    LaunchedEffect(onlyAllowedApps, visibleApps, appsOverride) {
        if (appsOverride != null) {
            installedApps = appsOverride
            return@LaunchedEffect
        }
        // C-33: the senior drawer discards everything outside visibleApps anyway, so it must not
        // pay for a full scan that decodes an icon per installed package. The caregiver drawer
        // genuinely needs the whole list.
        installedApps = if (onlyAllowedApps) {
            container.installedAppsRepository.getAppsFor(visibleApps.toSet())
        } else {
            container.installedAppsRepository.getInstalledApps()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Apps,
                contentDescription = null,
                tint = PrimaryBlueLight,
                modifier = Modifier.size(30.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.all_apps),
                color = TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Black
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (sortedEntries.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.app_drawer_empty),
                    color = TextSecondary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
            }
        } else {
            val gridState = rememberLazyGridState()
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .scrollIndicatorGrid(gridState)
            ) {
                items(sortedEntries, key = { it.stableKey }) { entry ->
                    when (entry) {
                        is DrawerEntry.Builtin -> BuiltinTile(entry.entry)
                        is DrawerEntry.App -> {
                    val item = entry.item
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(AppSurfaceVariant)
                            .border(1.5.dp, BevelBorder, RoundedCornerShape(20.dp))
                            .seniorClickable {
                                val isCallActive = container.telephonyCallManager.nativeCallActive.value ||
                                    container.telephonyCallManager.callStateFlow.value != null
                                val blockedDuringCall = org.calmaphone.app.core.policy.CallGuardPolicy.isAppBlockedDuringCall(
                                    packageName = item.packageName,
                                    isCallActive = isCallActive,
                                    antiScamEnabled = pinSecurityManager.antiScamWarningEnabledNow(),
                                    guardedPackages = pinSecurityManager.sensitiveAppsCallGuardNow()
                                )
                                if (blockedDuringCall) {
                                    blockedAppLabelDuringCall = item.label
                                } else {
                                    val launchIntent = context.packageManager.getLaunchIntentForPackage(item.packageName)
                                    if (launchIntent != null) {
                                        (context as? Activity)?.let { activity ->
                                            // C-05: go through the gate, which only pauses when lock task is
                                            // actually active. Calling pauseLockTaskMode directly latched the
                                            // process-wide pause flag on every icon tap even with nothing
                                            // pinned, killing the non-Device-Owner software guard for good.
                                            // B-12 / DP-01: and only once there is something to launch; keep lock task active if allowlisted.
                                            KioskGate.releaseForPackage(activity, item.packageName)
                                        }
                                        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                                        try {
                                            context.startActivity(launchIntent)
                                        } catch (e: Exception) {
                                            Log.e("AppDrawer", "Error starting activity for ${item.packageName}", e)
                                        }
                                    }
                                }
                            }
                            .padding(12.dp)
                    ) {
                        coil.compose.AsyncImage(
                            model = item.icon ?: container.installedAppsRepository.loadIcon(item.packageName),
                            contentDescription = item.label,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = item.label,
                            color = TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
                                }
                    }
}
    }

    blockedAppLabelDuringCall?.let { blockedLabel ->
        org.calmaphone.app.core.designsystem.SeniorDialog(
            title = stringResource(R.string.call_guard_blocked_title),
            message = stringResource(R.string.call_guard_blocked_body, blockedLabel),
            confirmLabel = stringResource(R.string.common_understood),
            onConfirm = { blockedAppLabelDuringCall = null },
            onDismiss = { blockedAppLabelDuringCall = null }
        )
    }
}

/** A built-in Home tile shown in the drawer because it did not fit on the grid (C-07). */
data class BuiltinDrawerEntry(
    val key: String,
    val labelRes: Int,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val background: androidx.compose.ui.graphics.Color,
    val onClick: () -> Unit,
    /** S-20: the icon colour the Home tile uses on this background (black on WhatsApp green). */
    val iconTint: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.White
)

/**
 * Maps an overflowed tile key to what the drawer needs to render it.
 *
 * L-05: the look comes from [HomeTileSpecs], the same table the Home grid reads. This function
 * used to carry its own icons and colours, and they disagreed with Home's: WhatsApp was a
 * microphone here and a chat bubble there, Messages was blue here and green there. A tile that
 * overflowed off the grid therefore changed appearance -- the same app, moved because the
 * caregiver enabled one more, looking like a different app.
 *
 * Returns null when the tile has no action wired for this drawer, so a caregiver-facing drawer
 * (which passes no actions) simply does not show built-ins.
 */
private fun builtinEntryFor(key: String, onClick: (() -> Unit)?): BuiltinDrawerEntry? {
    if (onClick == null) return null
    val spec = HomeTileSpecs.of(key) ?: return null
    // Phone, the drawer tile itself and SOS are pinned to the grid and never overflow here.
    if (HomeTiles.isPinned(key)) return null
    return BuiltinDrawerEntry(key, spec.labelRes, spec.icon, spec.accent, onClick, iconTint = spec.onAccent)
}

/** One drawer cell: either an installed app or a built-in tile that overflowed from Home (C-07). */
private sealed class DrawerEntry {
    abstract val stableKey: String

    data class App(val item: AppDrawerItem) : DrawerEntry() {
        override val stableKey: String get() = "app/${item.packageName}/${item.activityName}"
    }

    data class Builtin(val entry: BuiltinDrawerEntry) : DrawerEntry() {
        override val stableKey: String get() = "builtin/${entry.key}"
    }

    /** Label used for the alphabetical ordering; built-ins resolve their string resource. */
    fun labelOf(context: android.content.Context): String = when (this) {
        is App -> item.label
        is Builtin -> context.getString(entry.labelRes)
    }
}

/** Renders a built-in Home tile inside the drawer, matching the app cells around it. */
@Composable
private fun BuiltinTile(entry: BuiltinDrawerEntry) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(AppSurfaceVariant)
            .border(1.5.dp, BevelBorder, RoundedCornerShape(20.dp))
            .seniorClickable { entry.onClick() }
            .padding(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(entry.background),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = entry.icon,
                contentDescription = null,
                // S-20: white on WhatsApp green was about 2:1; the tile's own colour is readable.
                tint = entry.iconTint,
                modifier = Modifier.size(34.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        // T-213 R-08/R-09: maxLines = 2 broke "Contactos" mid-word ("Contacto / s") and gave the
        // row ragged tile heights. One line that shrinks to fit matches the app cells around it.
        val label = stringResource(entry.labelRes)
        var labelScale by remember(label) { mutableFloatStateOf(1f) }
        Text(
            text = label,
            color = TextPrimary,
            fontSize = TextSize.label * labelScale,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            onTextLayout = { result ->
                if (result.hasVisualOverflow && labelScale > 0.7f) labelScale *= 0.92f
            }
        )
    }
}
