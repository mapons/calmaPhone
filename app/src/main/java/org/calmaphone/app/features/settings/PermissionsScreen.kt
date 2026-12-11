package org.calmaphone.app.features.settings

import android.os.Build
import org.calmaphone.app.core.designsystem.HideSystemBarsInDialog
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.calmaphone.app.R
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.core.designsystem.scrollIndicatorColumn
import org.calmaphone.app.core.policy.features.FeatureStateManager
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.policy.LockScreenPolicy
import org.calmaphone.app.core.policy.SystemStateProbe
import org.calmaphone.app.core.system.SystemSettingsNavigator
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.features.settings.components.FeatureActivationDialog
import org.calmaphone.app.features.settings.components.GatedFeatureCard

/**
 * Functional capability descriptor representing a system feature in plain language.
 */
data class FunctionalCapabilityItem(
    val featureId: String,
    val titleRes: Int,
    val descriptionRes: Int,
    val icon: ImageVector,
    val defaultOrder: Int
)

/**
 * High-level list of functional capabilities requiring system permissions.
 */
val SYSTEM_FUNCTIONAL_CAPABILITIES = listOf(
    FunctionalCapabilityItem(
        featureId = "feature_custom_phone",
        titleRes = R.string.integrated_phone_title,
        descriptionRes = R.string.integrated_phone_desc,
        icon = Icons.Default.Call,
        defaultOrder = 1
    ),
    FunctionalCapabilityItem(
        featureId = "feature_incall_dialer",
        titleRes = R.string.integrated_incall_title,
        descriptionRes = R.string.integrated_incall_desc,
        icon = Icons.Default.PhoneInTalk,
        defaultOrder = 2
    ),
    FunctionalCapabilityItem(
        featureId = "feature_custom_sms",
        titleRes = R.string.integrated_sms_title,
        descriptionRes = R.string.integrated_sms_desc,
        icon = Icons.Default.Sms,
        defaultOrder = 3
    ),
    FunctionalCapabilityItem(
        featureId = "feature_custom_camera",
        titleRes = R.string.integrated_camera_title,
        descriptionRes = R.string.integrated_camera_desc,
        icon = Icons.Default.PhotoCamera,
        defaultOrder = 4
    ),
    FunctionalCapabilityItem(
        featureId = "feature_custom_gallery",
        titleRes = R.string.integrated_gallery_title,
        descriptionRes = R.string.integrated_gallery_desc,
        icon = Icons.Default.Image,
        defaultOrder = 5
    ),
    FunctionalCapabilityItem(
        featureId = "feature_custom_contacts",
        titleRes = R.string.cat_feat_feature_custom_contacts_title,
        descriptionRes = R.string.cat_feat_feature_custom_contacts_description,
        icon = Icons.Default.Person,
        defaultOrder = 6
    ),
    FunctionalCapabilityItem(
        featureId = "feature_calma_wa",
        titleRes = R.string.calma_wa_title,
        descriptionRes = R.string.cat_feat_feature_calma_wa_description,
        icon = Icons.AutoMirrored.Filled.Chat,
        defaultOrder = 7
    ),
    FunctionalCapabilityItem(
        featureId = "feature_sound_control",
        titleRes = R.string.cat_feat_feature_sound_control_title,
        descriptionRes = R.string.cat_feat_feature_sound_control_description,
        icon = Icons.AutoMirrored.Filled.VolumeUp,
        defaultOrder = 8
    ),
    FunctionalCapabilityItem(
        featureId = "feature_lock_screen",
        titleRes = R.string.cat_feat_feature_lock_screen_title,
        descriptionRes = R.string.cat_feat_feature_lock_screen_description,
        icon = Icons.Default.Lock,
        defaultOrder = 9
    ),
    FunctionalCapabilityItem(
        featureId = "feature_pinned_mode",
        titleRes = R.string.cat_feat_feature_pinned_mode_title,
        descriptionRes = R.string.cat_feat_feature_pinned_mode_description,
        icon = Icons.Default.Security,
        defaultOrder = 10
    )
)

/**
 * Whether [featureId] gets a card on this phone. T-308: the padlock exists only in Device Owner,
 * so a standard phone, which uses Android's own lock, neither lists it nor lets a caregiver
 * switch it on and be asked for its permissions.
 */
internal fun isCapabilityOffered(featureId: String, isDeviceOwner: Boolean): Boolean =
    featureId != LockScreenPolicy.FEATURE_ID || LockScreenPolicy.isAvailable(isDeviceOwner)

/**
 * Radical simplicity Permissions Management Screen designed for seniors and caregivers.
 *
 * UX Principles:
 * - Eliminates technical OS permission names and the confusing multi-tab filtering view.
 * - Groups features requiring permissions into intuitive categories:
 *   1. Action Required (features enabled but missing permissions - amber warning banner and cards)
 *   2. Active Features (features enabled and all permissions granted - green)
 *   3. Disabled Features (inactive features)
 * - Uses GatedFeatureCard with 3-state squircle indicators.
 * - Tapping any feature opens its activation/permission dialog (FeatureActivationDialog).
 */
@Composable
fun PermissionsScreen(
    onNavigateBack: () -> Unit,
    isWizardMode: Boolean = false,
    onWizardFinish: (() -> Unit)? = null,
    titleText: String? = null,
    subtitleText: String? = null
) {
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val stateManager = container.featureStateManager
    val isDeviceOwner = container.devicePolicyController.isDeviceOwner()
    val setupSnapshot by rememberSetupStatus()
    val lifecycleOwner = LocalLifecycleOwner.current

    var pendingFeatureActivationDialog by remember { mutableStateOf<String?>(null) }

    var isDefaultHome by remember { mutableStateOf(SystemStateProbe.isDefaultHome(context)) }
    val homeRoleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        isDefaultHome = SystemStateProbe.isDefaultHome(context)
        if (!isDefaultHome) {
            SystemSettingsNavigator.openChooseHomeApp(context)
        }
    }
    var showHomeNotSetWarningDialog by remember { mutableStateOf(false) }

    val launchHomeSettings: () -> Unit = {
        SystemSettingsNavigator.prepareForSystemScreen(context)
        try {
            homeRoleLauncher.launch(SystemSettingsNavigator.getSetDefaultHomeAppIntent(context))
        } catch (e: Exception) {
            android.util.Log.d("PermissionsScreen", "homeRoleLauncher failed, falling back to openChooseHomeApp", e)
            SystemSettingsNavigator.openChooseHomeApp(context)
        }
    }

    // Intercept back navigation to close active activation flow or navigate back
    BackHandler {
        if (pendingFeatureActivationDialog != null) {
            pendingFeatureActivationDialog = null
            stateManager.refreshSystemPermissions()
        } else {
            onNavigateBack()
        }
    }

    // Refresh permissions on resume when returning from Android system settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                stateManager.refreshSystemPermissions()
                isDefaultHome = SystemStateProbe.isDefaultHome(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val featureStates by stateManager.featureStatesFlow.collectAsState()
    val manufacturer = Build.MANUFACTURER

    // Build the list of capabilities that actually require system permissions on this device
    val capabilitiesWithPermissions = remember(stateManager, manufacturer, isDeviceOwner) {
        val predefinedIds = SYSTEM_FUNCTIONAL_CAPABILITIES.map { it.featureId }.toSet()
        val predefined = SYSTEM_FUNCTIONAL_CAPABILITIES.filter { item ->
            if (!isCapabilityOffered(item.featureId, isDeviceOwner)) return@filter false
            val feature = stateManager.catalog.getFeature(item.featureId)
            val reqPerms = feature?.getEffectiveRequiredPermissions(manufacturer) ?: emptySet()
            reqPerms.isNotEmpty()
        }

        // Dynamically include any additional catalog feature that has required permissions
        val additional = stateManager.catalog.features.values
            .filter { feat ->
                feat.id !in predefinedIds &&
                    isCapabilityOffered(feat.id, isDeviceOwner) &&
                    feat.getEffectiveRequiredPermissions(manufacturer).isNotEmpty()
            }
            .map { feat ->
                val icon = org.calmaphone.app.core.designsystem.permissions.mapIconStringToVector(feat.uxMetadata.iconName)
                // I-18: looked up by the catalog's resource NAME (kept from shrinking by
                // raw/keep.xml's cat_* rule). Looking up the translated title text as if it were a
                // name always returned 0.
                val titleRes = context.resources.getIdentifier("cat_feat_${feat.id}_title", "string", context.packageName)
                val descRes = context.resources.getIdentifier("cat_feat_${feat.id}_description", "string", context.packageName)
                FunctionalCapabilityItem(
                    featureId = feat.id,
                    titleRes = titleRes,
                    descriptionRes = descRes,
                    icon = icon,
                    defaultOrder = 100
                )
            }

        predefined + additional
    }

    // Partition capabilities into priority groups
    val degradedCapabilities = remember(capabilitiesWithPermissions, featureStates) {
        capabilitiesWithPermissions.filter { item ->
            val st = featureStates[item.featureId] ?: stateManager.getFeatureState(item.featureId)
            st.isEnabled && (st.isGated || st.missingPermissions.isNotEmpty())
        }
    }

    val activeCapabilities = remember(capabilitiesWithPermissions, featureStates) {
        capabilitiesWithPermissions.filter { item ->
            val st = featureStates[item.featureId] ?: stateManager.getFeatureState(item.featureId)
            st.isEnabled && !st.isGated && st.missingPermissions.isEmpty()
        }
    }

    val disabledCapabilities = remember(capabilitiesWithPermissions, featureStates) {
        capabilitiesWithPermissions.filter { item ->
            val st = featureStates[item.featureId] ?: stateManager.getFeatureState(item.featureId)
            !st.isEnabled
        }
    }

    val hasDegradedFeatures = degradedCapabilities.isNotEmpty()
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
            .padding(16.dp)
    ) {
        val displayTitle = titleText ?: stringResource(R.string.permissions_management_title)
        val displaySubtitle = subtitleText ?: if (isWizardMode) stringResource(R.string.wizard_apps_subtitle) else stringResource(R.string.permissions_screen_desc)

        // Header with back navigation button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Outside the wizard the shared VOLVER bar is the way back; the wizard has no bar.
            if (isWizardMode) {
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
            }
            Column {
                Text(
                    text = displayTitle,
                    color = TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = displaySubtitle,
                    color = TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .scrollIndicatorColumn(scrollState)
                .verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Priority banner if phone is not yet default launcher in wizard mode
            if (isWizardMode && !isDefaultHome && !isDeviceOwner) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(WarningAmber.copy(alpha = 0.12f))
                        .border(1.5.dp, WarningAmber.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Home, null, tint = WarningAmber, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.wizard_home_step_title),
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Black
                                )
                                Text(
                                    text = stringResource(R.string.wizard_home_step_desc),
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                        Elevated3DButton(
                            onClick = launchHomeSettings,
                            style = Button3DStyle.Primary,
                            height = 44.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.wizard_set_as_default),
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }
                }
            }
            val missingRequirements = setupSnapshot.status.missing
            val missingItems = setupSnapshot.status.missingItems
            val hasPendingRequirements = !setupSnapshot.allRequiredGranted

            // Status Summary Banner: Degraded features or pending setup requirements take priority
            if (hasPendingRequirements || hasDegradedFeatures) {
                // Priority Section: Amber attention banner
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF381E15))
                        .border(1.5.dp, WarningAmber, RoundedCornerShape(16.dp))
                        .padding(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = WarningAmber,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.permissions_attention_title),
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            if (missingItems.isNotEmpty()) {
                                val pendingNames = missingItems.map { item ->
                                    if (item.titleRes != 0) stringResource(item.titleRes) else item.id
                                }
                                Text(
                                    text = stringResource(R.string.wizard_pending_requirements_desc, pendingNames.joinToString(", ")),
                                    color = TextSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                )
                            } else if (hasPendingRequirements) {
                                val pendingNames = missingRequirements.map { req ->
                                    when (req) {
                                        org.calmaphone.app.core.policy.Requirement.CORE_PERMISSIONS -> stringResource(R.string.requirement_core_permissions)
                                        org.calmaphone.app.core.policy.Requirement.DEFAULT_DIALER -> stringResource(R.string.requirement_default_dialer)
                                        org.calmaphone.app.core.policy.Requirement.DEFAULT_HOME -> stringResource(R.string.requirement_default_home)
                                        org.calmaphone.app.core.policy.Requirement.DND_ACCESS -> stringResource(R.string.requirement_dnd_access)
                                        org.calmaphone.app.core.policy.Requirement.OVERLAY -> stringResource(R.string.requirement_overlay)
                                        org.calmaphone.app.core.policy.Requirement.DEVICE_ADMIN -> stringResource(R.string.requirement_device_admin)
                                    }
                                }
                                Text(
                                    text = stringResource(R.string.wizard_pending_requirements_desc, pendingNames.joinToString(", ")),
                                    color = TextSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                )
                            } else {
                                Text(
                                    text = stringResource(R.string.permissions_attention_desc),
                                    color = TextSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                    }
                }
            } else if (isDeviceOwner) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF0F351E))
                        .border(1.dp, SuccessGreen, RoundedCornerShape(16.dp))
                        .padding(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CheckCircle, null, tint = SuccessGreen, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.permissions_device_owner_active),
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = stringResource(R.string.permissions_device_owner_desc),
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
            } else {
                // All permissions up to date banner
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF0D2818))
                        .border(1.dp, SuccessGreen, RoundedCornerShape(16.dp))
                        .padding(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, null, tint = SuccessGreen, modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.permissions_all_ok_title),
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.permissions_all_ok_desc),
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            // 1. SECTION: Action Required (Amber warning cards)
            if (degradedCapabilities.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.permissions_attention_title).uppercase(),
                    color = WarningAmber,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )

                degradedCapabilities.forEach { item ->
                    val feature = stateManager.catalog.getFeature(item.featureId)
                    val title = if (item.titleRes != 0) stringResource(item.titleRes) else feature?.uxMetadata?.title ?: item.featureId
                    val description = if (item.descriptionRes != 0) stringResource(item.descriptionRes) else feature?.uxMetadata?.description ?: ""

                    GatedFeatureCard(
                        featureId = item.featureId,
                        title = title,
                        description = description,
                        icon = item.icon,
                        onRequestActivationFlow = { pendingFeatureActivationDialog = it },
                        onCardClick = { pendingFeatureActivationDialog = item.featureId }
                    )
                }
            }

            // 2. SECTION: Funcionalidades Activas (Green normal cards)
            if (activeCapabilities.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.permissions_active_features_title).uppercase(),
                    color = SuccessGreen,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )

                activeCapabilities.forEach { item ->
                    val feature = stateManager.catalog.getFeature(item.featureId)
                    val title = if (item.titleRes != 0) stringResource(item.titleRes) else feature?.uxMetadata?.title ?: item.featureId
                    val description = if (item.descriptionRes != 0) stringResource(item.descriptionRes) else feature?.uxMetadata?.description ?: ""

                    GatedFeatureCard(
                        featureId = item.featureId,
                        title = title,
                        description = description,
                        icon = item.icon,
                        onRequestActivationFlow = { pendingFeatureActivationDialog = it },
                        onCardClick = { pendingFeatureActivationDialog = item.featureId }
                    )
                }
            }

            // 3. SECTION: Disabled Features (Grey cards)
            if (disabledCapabilities.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.permissions_disabled_features_title).uppercase(),
                    color = TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )

                disabledCapabilities.forEach { item ->
                    val feature = stateManager.catalog.getFeature(item.featureId)
                    val title = if (item.titleRes != 0) stringResource(item.titleRes) else feature?.uxMetadata?.title ?: item.featureId
                    val description = if (item.descriptionRes != 0) stringResource(item.descriptionRes) else feature?.uxMetadata?.description ?: ""

                    GatedFeatureCard(
                        featureId = item.featureId,
                        title = title,
                        description = description,
                        icon = item.icon,
                        onRequestActivationFlow = { pendingFeatureActivationDialog = it },
                        onCardClick = { pendingFeatureActivationDialog = item.featureId }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }

        if (isWizardMode && onWizardFinish != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Elevated3DButton(
                onClick = {
                    if (!isDefaultHome && !isDeviceOwner) {
                        showHomeNotSetWarningDialog = true
                    } else {
                        onWizardFinish()
                    }
                },
                style = Button3DStyle.Success,
                height = 54.dp,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.wizard_continue_to_home),
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Black
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }

    // Interactive Activation & Permissions dialog
    if (pendingFeatureActivationDialog != null) {
        FeatureActivationDialog(
            featureId = pendingFeatureActivationDialog!!,
            onDismiss = {
                pendingFeatureActivationDialog = null
                stateManager.refreshSystemPermissions()
            },
            onFeatureActivated = {
                pendingFeatureActivationDialog = null
                stateManager.refreshSystemPermissions()
            }
        )
    }

    if (showHomeNotSetWarningDialog) {
        AlertDialog(
            onDismissRequest = { showHomeNotSetWarningDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.wizard_incomplete_title),
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                HideSystemBarsInDialog()
                Text(
                    text = stringResource(R.string.wizard_step_home_impact),
                    color = TextSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
            },
            confirmButton = {
                Elevated3DButton(
                    onClick = {
                        showHomeNotSetWarningDialog = false
                        launchHomeSettings()
                    },
                    style = Button3DStyle.Primary,
                    height = 42.dp,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.padding(horizontal = 4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.wizard_set_now),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showHomeNotSetWarningDialog = false
                        onWizardFinish?.invoke()
                    }
                ) {
                    Text(
                        text = stringResource(R.string.wizard_continue_anyway),
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            },
            containerColor = AppSurface
        )
    }
}
