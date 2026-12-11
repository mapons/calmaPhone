package org.calmaphone.app.core.designsystem.permissions

import androidx.compose.ui.text.style.Hyphens
import androidx.compose.material3.LocalTextStyle
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.core.net.toUri
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import org.calmaphone.app.core.di.AppContainerProvider
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.core.admin.KioskGate
import org.calmaphone.app.core.system.SystemSettingsNavigator
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.policy.ManufacturerHelper
import org.calmaphone.app.core.policy.features.FeatureStateManager
import org.calmaphone.app.core.policy.features.model.PermissionDefinition
import org.calmaphone.app.core.policy.features.model.PermissionType
import org.calmaphone.app.core.policy.features.model.SpecialAccessType
import org.calmaphone.app.core.sensors.ScreenLockHelper
import org.calmaphone.app.core.telephony.CalmaInCallService
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.DangerRed
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource
import org.calmaphone.app.R

/**
 * Filter mode by permission grant status.
 */
enum class PermissionStatusFilter {
    ALL,
    ONLY_MISSING,
    ONLY_GRANTED
}

/**
 * Dynamic filtering parameters for permissions view.
 */
data class PermissionFilterParams(
    val featureId: String? = null,
    val typeFilter: Set<PermissionType>? = null,
    val statusFilter: PermissionStatusFilter = PermissionStatusFilter.ALL,
    val showHeader: Boolean = true,
    val compactMode: Boolean = false
)

/**
 * Filterable, dynamic component to render system permissions.
 * Supports displaying all permissions or a filtered subset for a specific feature.
 */
@Composable
fun FilterablePermissionsView(
    filterParams: PermissionFilterParams,
    modifier: Modifier = Modifier,
    onAllResolved: () -> Unit = {}
) {
    val context = LocalContext.current
    val stateManager = LocalAppContainer.current.featureStateManager
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var refreshKey by remember { mutableIntStateOf(0) }
    var pendingOemPermForGuidance by remember { mutableStateOf<PermissionDefinition?>(null) }
    var isAwaitingOemConfirmation by remember { mutableStateOf(false) }

    // Re-evaluate on return to foreground (e.g. from system settings screens)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                stateManager.refreshSystemPermissions()
                refreshKey++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Resolve filtered permissions list
    val permissionsToShow = remember(filterParams, refreshKey) {
        val allPerms = if (filterParams.featureId != null) {
            val feature = stateManager.catalog.getFeature(filterParams.featureId)
            val effectiveIds = feature?.getEffectiveRequiredPermissions(Build.MANUFACTURER) ?: emptySet()
            effectiveIds.mapNotNull { stateManager.catalog.getPermission(it) }
        } else {
            stateManager.catalog.permissions.values.toList()
        }

        allPerms.filter { perm ->
            val typeMatches = filterParams.typeFilter == null || perm.type in filterParams.typeFilter
            val isGranted = stateManager.isPermissionGranted(perm.id)
            val statusMatches = when (filterParams.statusFilter) {
                PermissionStatusFilter.ALL -> true
                PermissionStatusFilter.ONLY_MISSING -> !isGranted
                PermissionStatusFilter.ONLY_GRANTED -> isGranted
            }
            typeMatches && statusMatches
        }
    }

    // Notify callback when all permissions in the current view are resolved
    LaunchedEffect(permissionsToShow, refreshKey) {
        if (permissionsToShow.isNotEmpty() && permissionsToShow.all { stateManager.isPermissionGranted(it.id) }) {
            onAllResolved()
        }
    }

    val activationEngine = rememberPermissionActivationEngine(
        permissions = permissionsToShow,
        featureId = filterParams.featureId,
        onAllResolved = onAllResolved
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (filterParams.showHeader && filterParams.featureId != null) {
            val feature = stateManager.catalog.getFeature(filterParams.featureId)
            if (feature != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(AppSurfaceVariant)
                        .padding(12.dp)
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.permreq_title, feature.uxMetadata.title),
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.permreq_intro),
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        val missingCount = permissionsToShow.count { !stateManager.isPermissionGranted(it.id) }
        if (missingCount > 0) {
            Elevated3DButton(
                onClick = { activationEngine.requestAllMissing() },
                enabled = !activationEngine.isCascading,
                style = Button3DStyle.Success,
                height = 46.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.activation_grant_all).uppercase(),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }

        if (permissionsToShow.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AppSurface)
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.permreq_none_matching),
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            }
        } else {
            permissionsToShow.forEach { perm ->
                val isGranted = stateManager.isPermissionGranted(perm.id)
                val isDenied = stateManager.isPermissionPermanentlyDenied(perm.id) || run {
                    val activity = context as? Activity
                    val manifest = perm.resolveManifestPermission(Build.VERSION.SDK_INT)
                    val requested = stateManager.isPermissionRequested(perm.id)
                    perm.type == PermissionType.RUNTIME && manifest != null && requested && activity != null && !ActivityCompat.shouldShowRequestPermissionRationale(activity, manifest)
                }
                PermissionRowItem(
                    permission = perm,
                    isGranted = isGranted,
                    // X-13: a permission this device cannot offer is not one the caregiver can
                    // go and grant. Without this, the row said PENDING for ever and its button
                    // opened a settings screen with no such toggle on it.
                    isAvailable = stateManager.isPermissionAvailable(perm.id),
                    compactMode = filterParams.compactMode,
                    onActionClick = { activationEngine.requestPermission(perm) },
                    isPermanentlyDenied = isDenied
                )
            }
        }
    }

    val oemPerm = activationEngine.pendingOemPerm ?: pendingOemPermForGuidance
    if (oemPerm != null) {
        val guidance = remember(context, oemPerm.id) { ManufacturerHelper.getOemGuidance(context, oemPerm.id) }
        OemPermissionGuidanceDialog(
            guidance = guidance,
            isAwaitingConfirmation = isAwaitingOemConfirmation,
            onOpenSettings = {
                (context as? Activity)?.let { KioskGate.releaseForSystemScreen(it) }
                val opened = ManufacturerHelper.openOemPermissionSettings(context, oemPerm.id)
                if (!opened) {
                    ManufacturerHelper.openAppDetailsSettings(context)
                }
                isAwaitingOemConfirmation = true
            },
            onConfirmed = {
                activationEngine.onConfirmOemDialog()
                pendingOemPermForGuidance = null
                isAwaitingOemConfirmation = false
                refreshKey++
            },
            onRetry = {
                (context as? Activity)?.let { KioskGate.releaseForSystemScreen(it) }
                val opened = ManufacturerHelper.openOemPermissionSettings(context, oemPerm.id)
                if (!opened) {
                    ManufacturerHelper.openAppDetailsSettings(context)
                }
            },
            onDismiss = {
                activationEngine.onDismissOemDialog()
                pendingOemPermForGuidance = null
                isAwaitingOemConfirmation = false
            }
        )
    }
}

@Composable
fun PermissionRowItem(
    permission: PermissionDefinition,
    isGranted: Boolean,
    compactMode: Boolean,
    onActionClick: () -> Unit,
    /** X-13: false when the device does not implement this access at all. */
    isAvailable: Boolean = true,
    isPermanentlyDenied: Boolean = false
) {
    val isActionable = !isGranted && isAvailable

    val backgroundColor by animateColorAsState(
        targetValue = when {
            isGranted -> Color(0xFF0D2818)
            !isAvailable -> AppSurface.copy(alpha = 0.6f)
            isPermanentlyDenied -> DangerRed.copy(alpha = 0.15f)
            else -> AppSurface
        },
        label = "permBg"
    )

    val borderColor by animateColorAsState(
        targetValue = when {
            isGranted -> SuccessGreen.copy(alpha = 0.5f)
            isPermanentlyDenied -> DangerRed.copy(alpha = 0.6f)
            isActionable -> PrimaryBlueLight.copy(alpha = 0.35f)
            else -> Color(0x22FFFFFF)
        },
        label = "permBorder"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(backgroundColor)
            .border(
                width = 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(16.dp)
            )
            .then(
                if (isActionable) {
                    Modifier.clickable(
                        role = Role.Button,
                        onClick = onActionClick
                    )
                } else Modifier
            )
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Thematic icon
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            isGranted -> SuccessGreen.copy(alpha = 0.15f)
                            isPermanentlyDenied -> DangerRed.copy(alpha = 0.2f)
                            isActionable -> PrimaryBlueLight.copy(alpha = 0.15f)
                            else -> Color(0x1AFFFFFF)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = mapIconStringToVector(permission.ux.icon),
                    contentDescription = null,
                    tint = when {
                        isGranted -> SuccessGreen
                        isPermanentlyDenied -> DangerRed
                        isActionable -> PrimaryBlueLight
                        else -> TextSecondary
                    },
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                // T-214 (P-14): a word too long for the column is hyphenated by the language's
                // rules instead of being split anywhere ("Predeterminad" / "a" at 320 dp).
                Text(
                    text = permission.ux.title,
                    color = TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    style = LocalTextStyle.current.copy(hyphens = Hyphens.Auto)
                )
                if (!compactMode && permission.ux.description.isNotBlank()) {
                    Text(
                        text = permission.ux.description,
                        color = TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }

                if (!isAvailable) {
                    Text(
                        text = stringResource(R.string.permission_unavailable_low_ram),
                        color = TextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                } else if (isPermanentlyDenied) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.activation_permission_denied_hint),
                        color = DangerRed,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                } else if (isActionable) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.permreq_tap_to_grant_hint),
                        color = PrimaryBlueLight,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                } else if (isGranted) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.action_granted),
                        color = SuccessGreen,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Check / Status action indicator
            when {
                !isAvailable -> {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x1AFFFFFF))
                            .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.permission_unavailable_badge),
                            color = TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                isGranted -> {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(SuccessGreen),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = stringResource(R.string.action_granted),
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                isPermanentlyDenied -> {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(DangerRed.copy(alpha = 0.2f))
                            .border(1.dp, DangerRed, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings).uppercase(),
                            color = DangerRed,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                else -> {
                    // Pending / Actionable: Checkbox ungranted outline + tap affordance arrow
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .border(1.5.dp, PrimaryBlueLight.copy(alpha = 0.8f), RoundedCornerShape(7.dp))
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = stringResource(R.string.permreq_tap_to_grant_hint),
                            tint = PrimaryBlueLight,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

fun mapIconStringToVector(iconName: String): ImageVector {
    return when (iconName) {
        "Call" -> Icons.Default.Call
        "Contacts" -> Icons.Default.Person
        "History" -> Icons.Default.History
        "PhoneInTalk" -> Icons.Default.PhoneInTalk
        "NotificationsActive" -> Icons.Default.NotificationsActive
        "Layers" -> Icons.Default.Layers
        "PhotoCamera" -> Icons.Default.PhotoCamera
        "Mic" -> Icons.Default.Mic
        "Sms" -> Icons.Default.Sms
        "MarkChatRead" -> Icons.Default.Sms
        "Send" -> Icons.AutoMirrored.Filled.Send
        "Notifications" -> Icons.Default.Notifications
        "Image" -> Icons.Default.Image
        "Security" -> Icons.Default.Security
        "PowerSettingsNew" -> Icons.Default.PowerSettingsNew
        else -> Icons.Default.Settings
    }
}
