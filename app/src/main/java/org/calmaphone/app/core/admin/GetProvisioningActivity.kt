package org.calmaphone.app.core.admin

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.CalmaLauncherTheme
import org.calmaphone.app.core.theme.PrimaryBlueDark
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import kotlinx.coroutines.launch

/**
 * Android Enterprise Provisioning Activity 1 (OOBE Method 1).
 * Invoked by ManagedProvisioning with GET_PROVISIONING_MODE action.
 * Displays terms and confirms Device Owner mode (Fully Managed).
 */
class GetProvisioningActivity : ComponentActivity() {

    internal var isBackDialogVisibleState by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Belt-and-braces alongside the manifest's BIND_DEVICE_ADMIN permission: provisioning
        // only ever runs during OOBE. If setup is already complete, finish immediately without
        // any side effect (never flip QR_PROVISIONED).
        if (ProvisioningStateHelper.isUserSetupComplete(this)) {
            Log.w(TAG, "User setup already complete: refusing to run GetProvisioningActivity")
            finish()
            return
        }

        Log.i(TAG, "Displaying Provisioning Mode screen (GetProvisioningActivity)...")

        val allowedModes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            intent.getIntegerArrayListExtra(DevicePolicyManager.EXTRA_PROVISIONING_ALLOWED_PROVISIONING_MODES)
        } else {
            null
        }

        val isModeAllowed = allowedModes == null || allowedModes.contains(DevicePolicyManager.PROVISIONING_MODE_FULLY_MANAGED_DEVICE)
        if (!isModeAllowed) {
            Log.e(TAG, "PROVISIONING_MODE_FULLY_MANAGED_DEVICE not allowed by system: $allowedModes")
        }

        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                isBackDialogVisibleState = true
            }
        })

        setContent {
            CalmaLauncherTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = AppBackground
                ) {
                    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
                    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                    val safeTopPadding = maxOf(cutoutTop, statusBarTop, 28.dp)
                    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

                    BackHandler(enabled = true) {
                        isBackDialogVisibleState = true
                    }

                    if (!isModeAllowed) {
                        IncompatibleModeScreen(
                            safeTopPadding = safeTopPadding,
                            navBarBottom = navBarBottom,
                            onExit = {
                                setResult(Activity.RESULT_CANCELED)
                                finish()
                            }
                        )
                    } else {
                        GetProvisioningScreen(
                            safeTopPadding = safeTopPadding,
                            navBarBottom = navBarBottom,
                            onAccept = {
                                Log.i(TAG, "Terms accepted. Returning PROVISIONING_MODE_FULLY_MANAGED_DEVICE...")
                                val container = (application as? org.calmaphone.app.core.di.AppContainerProvider)?.container
                                // T-161: Read OTA URL from provisioning admin extras if provided
                                val adminExtras = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    intent.getParcelableExtra(DevicePolicyManager.EXTRA_PROVISIONING_ADMIN_EXTRAS_BUNDLE, PersistableBundle::class.java)
                                } else {
                                    @Suppress("DEPRECATION")
                                    intent.getParcelableExtra(DevicePolicyManager.EXTRA_PROVISIONING_ADMIN_EXTRAS_BUNDLE)
                                }
                                val provisionedOtaUrl = adminExtras?.getString("ota_url") ?: adminExtras?.getString("update_url")
                                val provisionedFrpAccount = adminExtras?.getString("frp_account")
                                    ?: adminExtras?.getString("fleet_frp_account")
                                    ?: adminExtras?.getString("account")

                                this@GetProvisioningActivity.lifecycleScope.launch {
                                    container?.pinSecurityManager?.setQrProvisioned(true)
                                    if (!provisionedOtaUrl.isNullOrBlank() && provisionedOtaUrl.startsWith("https://", ignoreCase = true)) {
                                        container?.settingsStore?.set(SettingsCatalog.OTA_MANIFEST_URL, provisionedOtaUrl.trim())
                                    }
                                    if (!provisionedFrpAccount.isNullOrBlank()) {
                                        container?.settingsStore?.set(SettingsCatalog.FLEET_FRP_ACCOUNT, provisionedFrpAccount.trim())
                                    }
                                }
                                val resultIntent = Intent().apply {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                        putExtra(
                                            DevicePolicyManager.EXTRA_PROVISIONING_MODE,
                                            DevicePolicyManager.PROVISIONING_MODE_FULLY_MANAGED_DEVICE
                                        )
                                    }
                                }
                                setResult(Activity.RESULT_OK, resultIntent)
                                finish()
                            }
                        )

                        if (isBackDialogVisibleState) {
                            ProvisioningBackConfirmDialog(
                                onConfirmCancel = {
                                    isBackDialogVisibleState = false
                                    setResult(Activity.RESULT_CANCELED)
                                    finish()
                                },
                                onDismiss = {
                                    isBackDialogVisibleState = false
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    companion object {
        private const val TAG = "GetProvisioning"
    }
}

@Composable
fun ProvisioningBackConfirmDialog(
    onConfirmCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.provisioning_cancel_title),
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp
            )
        },
        text = {
            Text(
                text = stringResource(R.string.provisioning_cancel_warning),
                color = TextSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        },
        confirmButton = {
            Elevated3DButton(
                onClick = onConfirmCancel,
                style = Button3DStyle.Danger,
                height = 48.dp
            ) {
                Text(
                    text = stringResource(R.string.provisioning_confirm_cancel),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
        },
        dismissButton = {
            Elevated3DButton(
                onClick = onDismiss,
                style = Button3DStyle.Surface,
                height = 48.dp
            ) {
                Text(
                    text = stringResource(R.string.provisioning_continue_setup),
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
        },
        containerColor = AppSurface,
        shape = RoundedCornerShape(20.dp)
    )
}

@Composable
fun IncompatibleModeScreen(
    safeTopPadding: androidx.compose.ui.unit.Dp,
    navBarBottom: androidx.compose.ui.unit.Dp,
    onExit: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = safeTopPadding, bottom = navBarBottom + 16.dp, start = 20.dp, end = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 32.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFE53935).copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Cancel,
                    contentDescription = null,
                    tint = Color(0xFFE53935),
                    modifier = Modifier.size(42.dp)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.provisioning_incompatible_mode_title),
                color = Color(0xFFE53935),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.provisioning_incompatible_mode_desc),
                color = TextSecondary,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
        }

        Elevated3DButton(
            onClick = onExit,
            style = Button3DStyle.Danger,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(R.string.provisioning_confirm_cancel),
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun GetProvisioningScreen(
    safeTopPadding: androidx.compose.ui.unit.Dp,
    navBarBottom: androidx.compose.ui.unit.Dp,
    onAccept: () -> Unit
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = safeTopPadding, bottom = navBarBottom + 16.dp, start = 18.dp, end = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Scrollable Content
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scrollState),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(10.dp))

            // Header Icon
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(listOf(PrimaryBlueLight, PrimaryBlueDark))
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Shield,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(42.dp)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = stringResource(R.string.app_name),
                color = TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.5.sp
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = stringResource(R.string.provisioning_terms_title),
                color = PrimaryBlueLight,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Terms and Features Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(AppSurface)
                    .border(2.dp, Color(0x33FFFFFF), RoundedCornerShape(20.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = stringResource(R.string.provisioning_terms_desc),
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 20.sp
                )

                TermsFeatureItem(
                    icon = Icons.Default.Security,
                    title = stringResource(R.string.admin_submenu_security),
                    desc = stringResource(R.string.provisioning_feature_1)
                )

                TermsFeatureItem(
                    icon = Icons.Default.Phone,
                    title = stringResource(R.string.contacts_title),
                    desc = stringResource(R.string.provisioning_feature_2)
                )

                TermsFeatureItem(
                    icon = Icons.Default.Handshake,
                    title = stringResource(R.string.security_user_desktop_title),
                    desc = stringResource(R.string.provisioning_feature_3)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }

        // Accept and Continue Button
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Elevated3DButton(
                onClick = onAccept,
                style = Button3DStyle.Success,
                height = 60.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.CheckCircle, null, tint = Color.White, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.provisioning_accept_continue),
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }
    }
}

@Composable
private fun TermsFeatureItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    desc: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(PrimaryBlueLight.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = PrimaryBlueLight,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = desc,
                color = TextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )
        }
    }
}
