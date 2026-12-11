package org.calmaphone.app.features.home.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.material3.Text
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import org.calmaphone.app.R
import org.calmaphone.app.core.data.AppDrawerItem
import org.calmaphone.app.core.policy.HomeLayout
import org.calmaphone.app.core.policy.HomeTiles
import org.calmaphone.app.core.designsystem.HomeTileSpecs
import org.calmaphone.app.core.theme.OnTileSurface
import org.calmaphone.app.core.theme.TextSize
import org.calmaphone.app.core.theme.TileSurface
import org.calmaphone.app.core.designsystem.SeniorTile



private sealed class GridTileItem {
    abstract val key: String

    data class Action(
        /** L-05: how the tile looks comes from the one shared table, not from this call site. */
        val spec: HomeTileSpecs.Spec,
        val isLongPress: Boolean = false,
        /** X-05: enabled but missing a permission it needs, so it cannot actually work. */
        val needsRepair: Boolean = false,
        /** M-06: a Premium feature the device is not entitled to; it runs in its degraded form. */
        val premiumLocked: Boolean = false,
        /** New items waiting behind this tile (unread messages); 0 shows no counter. */
        val unreadCount: Int = 0,
        val onClick: () -> Unit
    ) : GridTileItem() {
        override val key: String get() = spec.key
    }

    data class ExternalApp(
        override val key: String,
        val app: AppDrawerItem,
        val onClick: () -> Unit
    ) : GridTileItem()
}

@Composable
fun HomeActionGrid(
    columns: Int = 2,
    isCalmaWaEnabled: Boolean,
    isSmsEnabled: Boolean,
    isPhoneEnabled: Boolean,
    isCameraEnabled: Boolean,
    isGalleryEnabled: Boolean = false,
    isContactsEnabled: Boolean = false,
    isIdentityEnabled: Boolean = false,
    isMapEnabled: Boolean = false,
    isSosEnabled: Boolean,
    sosName: String? = null,
    isExternalAppsEnabled: Boolean = false,
    /** X-05: feature ids that are on but cannot work; their tiles carry a repair badge. */
    featuresNeedingRepair: Set<String> = emptySet(),
    /** M-06: feature ids that are Premium and not unlocked; their tiles carry a padlock badge. */
    premiumLockedFeatures: Set<String> = emptySet(),
    /** Unread SMS, shown as a counter on the Messages tile. */
    unreadMessageCount: Int = 0,
    favoriteApps: List<AppDrawerItem> = emptyList(),
    onWhatsAppClick: () -> Unit,
    onMessagesClick: () -> Unit,
    onAppsClick: () -> Unit,
    onPhoneClick: () -> Unit,
    onCameraClick: () -> Unit,
    onGalleryClick: () -> Unit = {},
    onContactsClick: () -> Unit = {},
    onIdentityClick: () -> Unit = {},
    onMapClick: () -> Unit = {},
    onOpenExternalApp: (AppDrawerItem) -> Unit = {},
    onSosClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val effectiveColumns = columns.coerceIn(2, 3)

    // Check for an external dialer fallback if internal phone is disabled
    val dialerContext = androidx.compose.ui.platform.LocalContext.current
    val externalDialer = remember(isPhoneEnabled, favoriteApps) {
        if (!isPhoneEnabled) {
            // I-18: the app that actually answers ACTION_DIAL first; the name matching below only
            // as a fallback, since it knew three languages and a handful of package words.
            val dialPackage = try {
                dialerContext.packageManager.resolveActivity(
                    android.content.Intent(android.content.Intent.ACTION_DIAL),
                    android.content.pm.PackageManager.MATCH_DEFAULT_ONLY
                )?.activityInfo?.packageName
            } catch (e: Exception) {
                null
            }
            favoriteApps.firstOrNull { it.packageName == dialPackage } ?: favoriteApps.firstOrNull { app ->
                val pkg = app.packageName.lowercase()
                val lbl = app.label.lowercase()
                pkg.contains("dialer") || pkg.contains("phone") || pkg.contains("call") ||
                        lbl.contains("teléfono") || lbl.contains("telefono") || lbl.contains("phone") || lbl.contains("marcador")
            }
        } else null
    }

    // Build the ordered list of items:
    // Item 0 is always the phone (internal or external dialer).
    // Subsequent items: WhatsApp, Messages, Camera, Gallery, Contacts, Identity, Map, remaining favorite apps, All Apps, SOS.
    val visibleItems = remember(
        isPhoneEnabled, externalDialer, isCalmaWaEnabled, isSmsEnabled, isCameraEnabled,
        isGalleryEnabled, isContactsEnabled, isIdentityEnabled, isMapEnabled, favoriteApps,
        isExternalAppsEnabled, isSosEnabled, featuresNeedingRepair, premiumLockedFeatures,
        unreadMessageCount,
        effectiveColumns,
        onPhoneClick, onWhatsAppClick, onMessagesClick, onCameraClick, onGalleryClick,
        onContactsClick, onIdentityClick, onMapClick, onOpenExternalApp, onAppsClick, onSosClick
    ) {
        val items = mutableListOf<GridTileItem>()

        // 1. Phone (Priority 1 -> Bottom-Right slot)
        if (isPhoneEnabled) {
            items.add(
                GridTileItem.Action(
                    spec = HomeTileSpecs.of(HomeTiles.PHONE)!!,
                    needsRepair = HomeTiles.FeatureIds.PHONE in featuresNeedingRepair,
                    premiumLocked = HomeTiles.FeatureIds.PHONE in premiumLockedFeatures,
                    onClick = onPhoneClick
                )
            )
        } else if (externalDialer != null) {
            items.add(
                GridTileItem.ExternalApp(
                    key = "dialer_${externalDialer.packageName}",
                    app = externalDialer,
                    onClick = { onOpenExternalApp(externalDialer) }
                )
            )
        }

        // 2. WhatsApp
        if (isCalmaWaEnabled) {
            items.add(
                GridTileItem.Action(
                    spec = HomeTileSpecs.of(HomeTiles.CALMA_WA)!!,
                    needsRepair = HomeTiles.FeatureIds.CALMA_WA in featuresNeedingRepair,
                    premiumLocked = HomeTiles.FeatureIds.CALMA_WA in premiumLockedFeatures,
                    onClick = onWhatsAppClick
                )
            )
        }

        // 3. SMS / Messages
        if (isSmsEnabled) {
            items.add(
                GridTileItem.Action(
                    spec = HomeTileSpecs.of(HomeTiles.SMS)!!,
                    needsRepair = HomeTiles.FeatureIds.SMS in featuresNeedingRepair,
                    premiumLocked = HomeTiles.FeatureIds.SMS in premiumLockedFeatures,
                    unreadCount = unreadMessageCount,
                    onClick = onMessagesClick
                )
            )
        }

        // 4. Camera
        if (isCameraEnabled) {
            items.add(
                GridTileItem.Action(
                    spec = HomeTileSpecs.of(HomeTiles.CAMERA)!!,
                    needsRepair = HomeTiles.FeatureIds.CAMERA in featuresNeedingRepair,
                    premiumLocked = HomeTiles.FeatureIds.CAMERA in premiumLockedFeatures,
                    onClick = onCameraClick
                )
            )
        }

        // 5. Photos / Gallery
        if (isGalleryEnabled) {
            items.add(
                GridTileItem.Action(
                    spec = HomeTileSpecs.of(HomeTiles.GALLERY)!!,
                    needsRepair = HomeTiles.FeatureIds.GALLERY in featuresNeedingRepair,
                    premiumLocked = HomeTiles.FeatureIds.GALLERY in premiumLockedFeatures,
                    onClick = onGalleryClick
                )
            )
        }

        // 6. Contacts
        if (isContactsEnabled) {
            items.add(
                GridTileItem.Action(
                    spec = HomeTileSpecs.of(HomeTiles.CONTACTS)!!,
                    needsRepair = HomeTiles.FeatureIds.CONTACTS in featuresNeedingRepair,
                    premiumLocked = HomeTiles.FeatureIds.CONTACTS in premiumLockedFeatures,
                    onClick = onContactsClick
                )
            )
        }

        // 7. Calma ID / My details
        if (isIdentityEnabled) {
            items.add(
                GridTileItem.Action(
                    spec = HomeTileSpecs.of(HomeTiles.IDENTITY)!!,
                    needsRepair = HomeTiles.FeatureIds.IDENTITY in featuresNeedingRepair,
                    premiumLocked = HomeTiles.FeatureIds.IDENTITY in premiumLockedFeatures,
                    onClick = onIdentityClick
                )
            )
        }

        // 8. Calma Map
        if (isMapEnabled) {
            items.add(
                GridTileItem.Action(
                    spec = HomeTileSpecs.of(HomeTiles.MAP)!!,
                    needsRepair = HomeTiles.FeatureIds.MAP in featuresNeedingRepair,
                    premiumLocked = HomeTiles.FeatureIds.MAP in premiumLockedFeatures,
                    onClick = onMapClick
                )
            )
        }

        // 9. Remaining Favorite External Apps
        val remainingFavorites = if (externalDialer != null) {
            favoriteApps.filter { it.packageName != externalDialer.packageName }
        } else {
            favoriteApps
        }
        for (fav in remainingFavorites) {
            items.add(
                GridTileItem.ExternalApp(
                    key = "app_${fav.packageName}",
                    app = fav,
                    onClick = { onOpenExternalApp(fav) }
                )
            )
        }

        // 6. External Apps Drawer launcher. Added unconditionally here and filtered below by the
        // capacity split, which forces it in whenever anything overflowed -- otherwise the overflow
        // would have nowhere to be reached from.
        run {
            items.add(
                GridTileItem.Action(
                    spec = HomeTileSpecs.of(HomeTiles.APPS_DRAWER)!!,
                    onClick = onAppsClick
                )
            )
        }

        // 7. SOS
        if (isSosEnabled) {
            items.add(
                GridTileItem.Action(
                    spec = HomeTileSpecs.of(HomeTiles.SOS)!!,
                    isLongPress = true,
                    onClick = onSosClick
                )
            )
        }

        if (items.isEmpty()) return@remember emptyList<GridTileItem>()

        // C-07: honour the grid's capacity. Everything that does not fit moves to the app drawer
        // instead of being laid out past the bottom of the screen.
        val split = HomeTiles.split(
            ordered = items.map { it.key }.filterNot { it == HomeTiles.APPS_DRAWER },
            columns = effectiveColumns,
            drawerEnabled = isExternalAppsEnabled
        )
        val keysOnGrid = split.onGrid.toSet()
        items.filter { it.key in keysOnGrid }
    }

    if (visibleItems.isEmpty()) return

    val numRows = (visibleItems.size + effectiveColumns - 1) / effectiveColumns
    val spacing = if (effectiveColumns == 3) 10.dp else 12.dp

    // Layout: Right-to-Left, Bottom-to-Top
    // We display rows from screen top to bottom (rowFromBottom: numRows - 1 downTo 0).
    // In each row, columns render left-to-right (col: 0 until effectiveColumns).
    // An item's position from the right in this row is (effectiveColumns - 1 - col).
    // Thus itemIndex = rowFromBottom * effectiveColumns + (effectiveColumns - 1 - col).
    // C-07: the grid must never be taller than the space it was given.
    //
    // Rows used to be a fixed 106/116 dp each with no ceiling, inside a Column that does not
    // scroll, so once the caregiver enabled enough built-in tiles the surplus rows were laid out
    // past the bottom of the screen. Because rows render from the last one down to row 0, the row
    // that fell off was row 0 -- whose right-hand slot is deliberately the Phone tile. The senior
    // was left unable to call anyone, which is the failure this product exists to prevent.
    //
    // The rows now share the available height instead: with many tiles they get shorter, and
    // everything stays on screen. Tiles will not shrink below MIN_TILE_HEIGHT, which keeps the
    // touch target usable; if even that does not fit, the caregiver has enabled more than the
    // screen can hold and the admin capacity warning is the right place to say so.
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 0.dp)
    ) {
        // Dp has no isFinite; an unbounded parent surfaces as Constraints.Infinity here.
        val bounded = constraints.hasBoundedHeight
        val available = maxHeight
        val rowHeight = if (bounded && available > 0.dp) {
            ((available - spacing * (numRows - 1)) / numRows)
                .coerceIn(MIN_TILE_HEIGHT, defaultTileHeight(effectiveColumns))
        } else {
            // Unbounded (the parent gave us no ceiling): keep the historical fixed height.
            defaultTileHeight(effectiveColumns)
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // C-36: the placement arithmetic lives in HomeLayout, so the test that checks it is
            // testing this code rather than a copy of it.
            for (row in HomeLayout.visualGridIndices(visibleItems.size, effectiveColumns)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (itemIndex in row) {
                        if (itemIndex != null) {
                            GridItemTile(
                                item = visibleItems[itemIndex],
                                columns = effectiveColumns,
                                tileHeight = rowHeight,
                                sosName = sosName,
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

/**
 * The tile height to use when there is room for it (L-06).
 *
 * Raised from 106/116dp so the larger icon and the two-line label have somewhere to go. This is a
 * ceiling, not a fixed size: the rows still share whatever height the screen actually offers.
 */
private fun defaultTileHeight(columns: Int): Dp = if (columns == 3) 126.dp else 140.dp

/** Never shrink a tile below this: it has to stay a comfortable target for an unsteady hand. */
private val MIN_TILE_HEIGHT = 64.dp

/** Below this the label gets one line: two would not leave the icon usable room (L-06). */
private val TWO_LINE_LABEL_MIN_HEIGHT = 104.dp

/** Vertical padding inside a tile, matching SeniorTile's own. */
private val TILE_PADDING = 8.dp

/** Space between the icon circle and the label. */
private val ICON_LABEL_GAP = 6.dp

/** Approximate line box for a label, as a multiple of its font size. */
private const val LINE_HEIGHT_FACTOR = 1.3f

@Composable
private fun GridItemTile(
    item: GridTileItem,
    columns: Int,
    tileHeight: Dp,
    sosName: String? = null,
    modifier: Modifier = Modifier
) {
    // L-06: the tile sizes itself from the height it actually got, and its contents are sized to
    // FIT that height rather than hoping they will.
    //
    // The icons were 26-30dp and the labels 15-17sp on one line -- small type on the surface this
    // product exists to make legible -- and a label longer than the tile became "Mensaj...", which
    // is not a word the reader can recover. They could not simply be raised, because the rows
    // share whatever height the screen offers and shrink towards MIN_TILE_HEIGHT when the
    // caregiver enables many tiles: a fixed large circle plus two lines would then have spilled
    // out of the tile. (The old fixed 46dp circle plus a 15sp line already did, at the smallest
    // sizes; Compose simply drew it overlapping.)
    //
    // So the circle takes the room the label does not, and gets the large version whenever there
    // is room for it.
    val cornerRadius = if (columns == 3) 20.dp else 24.dp
    val labelMaxLines = if (tileHeight >= TWO_LINE_LABEL_MIN_HEIGHT) 2 else 1
    val fontSize = when {
        columns == 3 -> TextSize.label
        tileHeight >= TWO_LINE_LABEL_MIN_HEIGHT -> TextSize.body
        else -> TextSize.label
    }
    val labelBlock = (fontSize.value * LINE_HEIGHT_FACTOR * labelMaxLines).dp
    val circleSize = (tileHeight - TILE_PADDING * 2 - ICON_LABEL_GAP - labelBlock)
        .coerceIn(20.dp, 64.dp)
    val iconSize = circleSize * 0.62f

    when (item) {
        is GridTileItem.Action -> {
            SeniorTile(
                icon = item.spec.icon,
                label = stringResource(item.spec.labelRes),
                onClick = item.onClick,
                modifier = modifier,
                tileHeight = tileHeight,
                background = TileSurface,
                iconTint = item.spec.onAccent,
                iconBackground = item.spec.accent,
                labelColor = OnTileSurface,
                circleSize = circleSize,
                iconSize = iconSize,
                labelSize = fontSize,
                labelMaxLines = labelMaxLines,
                cornerRadius = cornerRadius,
                holdMillis = if (item.isLongPress) SOS_HOLD_MILLIS else null,
                // S-08: releasing SOS early said "hold to open"; it now says who holding calls.
                holdHint = if (item.isLongPress) {
                    if (!sosName.isNullOrBlank()) {
                        stringResource(R.string.sos_hold_hint_contact, sosName)
                    } else {
                        stringResource(R.string.sos_hold_hint)
                    }
                } else null,
                badge = when {
                    item.needsRepair -> {
                        {
                            // X-05: this feature is switched on but a permission it needs is
                            // missing, so it cannot do its job. The tile stays -- taking the Phone
                            // button away because READ_CONTACTS was revoked would be the worse
                            // failure -- and says so instead of looking healthy.
                            TileBadge(
                                icon = Icons.Default.Warning,
                                background = HomeTileSpecs.of(HomeTiles.SOS)!!.accent,
                                contentDescription = stringResource(
                                    R.string.home_tile_needs_repair,
                                    stringResource(item.spec.labelRes)
                                )
                            )
                        }
                    }
                    item.unreadCount > 0 -> {
                        {
                            // The senior looks at the button they are about to press, not at the
                            // feed card above the grid: the tile itself says there is news.
                            CountBadge(
                                count = item.unreadCount,
                                contentDescription = pluralStringResource(
                                    R.plurals.feed_unread_messages,
                                    item.unreadCount,
                                    item.unreadCount
                                )
                            )
                        }
                    }
                    item.premiumLocked -> {
                        {
                            // M-06: Premium is not unlocked, so this feature runs in its degraded
                            // form. The tile keeps working; the padlock is for the family, who
                            // are the ones who can do something about it.
                            TileBadge(
                                icon = Icons.Default.Lock,
                                background = PREMIUM_BADGE_COLOR,
                                contentDescription = stringResource(
                                    R.string.home_tile_premium_locked,
                                    stringResource(item.spec.labelRes)
                                )
                            )
                        }
                    }
                    else -> null
                }
            )
        }

        is GridTileItem.ExternalApp -> {
            SeniorTile(
                label = item.app.label,
                onClick = item.onClick,
                modifier = modifier,
                tileHeight = tileHeight,
                background = TileSurface,
                labelColor = OnTileSurface,
                labelSize = fontSize,
                labelMaxLines = labelMaxLines,
                cornerRadius = cornerRadius
            ) {
                if (item.app.icon != null) {
                    coil.compose.AsyncImage(
                        model = item.app.icon,
                        contentDescription = null,
                        modifier = Modifier.size(circleSize)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(circleSize)
                            .clip(CircleShape)
                            .background(HomeTileSpecs.of(HomeTiles.APPS_DRAWER)!!.accent),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Apps,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(iconSize)
                        )
                    }
                }
            }
        }
    }
}

/** A small round marker in a tile's top-right corner: the repair warning or the premium padlock. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.TileBadge(
    icon: ImageVector,
    background: Color,
    contentDescription: String
) {
    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(6.dp)
            .size(26.dp)
            .clip(CircleShape)
            .background(background),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(16.dp)
        )
    }
}

/** A red counter in a tile's top-right corner, large enough to read without glasses. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.CountBadge(count: Int, contentDescription: String) {
    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(6.dp)
            .defaultMinSize(minWidth = 36.dp, minHeight = 36.dp)
            .clip(CircleShape)
            .background(COUNT_BADGE_COLOR)
            .padding(horizontal = 6.dp)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (count > MAX_BADGE_COUNT) "$MAX_BADGE_COUNT+" else count.toString(),
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1
        )
    }
}

private const val MAX_BADGE_COUNT = 99
private val COUNT_BADGE_COLOR = Color(0xFFDC2626)

/** Slate, not amber or red: the padlock is information for the family, not an alarm. */
private val PREMIUM_BADGE_COLOR = Color(0xFF475569)

/**
 * How long the SOS tile must be held.
 *
 * Longer than the admin gate on purpose: the cost of a missed emergency call is a delay, and the
 * cost of an accidental one is an ambulance.
 */
private const val SOS_HOLD_MILLIS = 2000L
