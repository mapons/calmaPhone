package org.calmaphone.app.core.admin

import android.app.Activity
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stars
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import org.calmaphone.app.R
import org.calmaphone.app.core.contracts.IDevicePolicyController
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.CalmaLauncherTheme
import org.calmaphone.app.core.theme.PrimaryBlueDark
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

enum class ProvisioningStepState {
    PENDING,
    RUNNING,
    SUCCESS,
    FAILED
}

/**
 * Policy compliance and provisioning visual screen (OOBE Method 1).
 * Invoked by Android Enterprise (ManagedProvisioning) with ADMIN_POLICY_COMPLIANCE action.
 */
class PolicyComplianceActivity : ComponentActivity() {

    internal var policyControllerOverride: IDevicePolicyController? = null

    internal val policyController: IDevicePolicyController
        get() = policyControllerOverride
            ?: (application as? org.calmaphone.app.core.di.AppContainerProvider)?.container?.devicePolicyController
            ?: DeviceOwnerPolicyManager(this)

    private val isCompleted = AtomicBoolean(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Belt-and-braces alongside the manifest's BIND_DEVICE_ADMIN permission: provisioning
        // only ever runs during OOBE. If setup is already complete, finish immediately without
        // any side effect (never flip QR_PROVISIONED, never render the fake "protection active"
        // success screen).
        if (ProvisioningStateHelper.isUserSetupComplete(this)) {
            Log.w(TAG, "User setup already complete: refusing to run PolicyComplianceActivity")
            finish()
            return
        }

        Log.i(TAG, "Starting PolicyComplianceActivity provisioning screen...")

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

                    PolicyComplianceScreen(
                        policyController = policyController,
                        safeTopPadding = safeTopPadding,
                        navBarBottom = navBarBottom,
                        onComplete = ::completeProvisioning
                    )
                }
            }
        }
    }

    internal fun completeProvisioning() {
        if (!isCompleted.compareAndSet(false, true)) {
            Log.d(TAG, "Provisioning completion already processed; ignoring duplicate call")
            return
        }
        try {
            val container = (application as? org.calmaphone.app.core.di.AppContainerProvider)?.container
            lifecycleScope.launch {
                container?.pinSecurityManager?.setQrProvisioned(true)
            }
            Log.i(TAG, "Setting default launcher in PolicyComplianceActivity...")
            policyController.setAsDefaultLauncher()
        } catch (e: Exception) {
            Log.e(TAG, "Error in PolicyComplianceActivity", e)
        }
        Log.i(TAG, "Completing PolicyComplianceActivity with RESULT_OK...")
        setResult(Activity.RESULT_OK)
        finish()
    }

    companion object {
        private const val TAG = "PolicyCompliance"
    }
}

@Suppress("TooGenericExceptionCaught")
@Composable
fun PolicyComplianceScreen(
    policyController: IDevicePolicyController,
    safeTopPadding: androidx.compose.ui.unit.Dp,
    navBarBottom: androidx.compose.ui.unit.Dp,
    onComplete: () -> Unit
) {
    var step1State by remember { mutableStateOf(ProvisioningStepState.PENDING) }
    var step2State by remember { mutableStateOf(ProvisioningStepState.PENDING) }
    var step3State by remember { mutableStateOf(ProvisioningStepState.PENDING) }
    var progress by remember { mutableFloatStateOf(0.15f) }
    var isDone by remember { mutableStateOf(false) }
    var hasError by remember { mutableStateOf(false) }
    var attemptCount by remember { mutableIntStateOf(0) }

    LaunchedEffect(attemptCount) {
        hasError = false
        isDone = false
        step1State = ProvisioningStepState.RUNNING
        step2State = ProvisioningStepState.PENDING
        step3State = ProvisioningStepState.PENDING
        progress = 0.20f

        // Step 1: Device Owner & Default Home
        if (!policyController.isDeviceOwner()) {
            step1State = ProvisioningStepState.FAILED
            hasError = true
            return@LaunchedEffect
        }
        try {
            policyController.setAsDefaultLauncher()
        } catch (_: Exception) {
            step1State = ProvisioningStepState.FAILED
            hasError = true
            return@LaunchedEffect
        }
        step1State = ProvisioningStepState.SUCCESS
        progress = 0.45f
        delay(250)

        // Step 2: Runtime permissions & Initial Policy Application
        step2State = ProvisioningStepState.RUNNING
        progress = 0.65f
        val failures = try {
            policyController.applyInitialProvisioningPolicies()
        } catch (e: Exception) {
            listOf("exception: ${e.message}")
        }

        if (failures.contains("not_device_owner") || failures.contains("default_launcher")) {
            step1State = ProvisioningStepState.FAILED
            step2State = ProvisioningStepState.PENDING
            hasError = true
            return@LaunchedEffect
        }

        if (failures.contains("runtime_permissions")) {
            step2State = ProvisioningStepState.FAILED
            hasError = true
            return@LaunchedEffect
        }

        step2State = ProvisioningStepState.SUCCESS
        progress = 0.80f
        delay(250)

        // Step 3: Security & Restrictions
        step3State = ProvisioningStepState.RUNNING
        progress = 0.90f
        val restrictionFailures = listOf("user_restrictions", "disable_keyguard", "disable_status_bar")
        if (failures.any { it in restrictionFailures }) {
            step3State = ProvisioningStepState.FAILED
            hasError = true
            return@LaunchedEffect
        }

        step3State = ProvisioningStepState.SUCCESS
        progress = 1.0f
        isDone = true
        delay(800)
        onComplete()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = safeTopPadding, bottom = navBarBottom + 16.dp, start = 20.dp, end = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Header with Icon and Branding
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(listOf(PrimaryBlueLight, PrimaryBlueDark))
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Phone,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(44.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.app_name),
                color = TextPrimary,
                fontSize = 28.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.5.sp
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = stringResource(R.string.compliance_title),
                color = PrimaryBlueLight,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(
                    if (hasError) R.string.compliance_failed else R.string.compliance_desc
                ),
                color = if (hasError) Color(0xFFE53935) else TextSecondary,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp)
            )
        }

        // Provisioning Steps Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(AppSurface)
                .border(2.dp, Color(0x33FFFFFF), RoundedCornerShape(20.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ProvisioningStepItem(
                icon = Icons.Default.Security,
                title = stringResource(R.string.device_owner_active),
                subtitle = stringResource(R.string.compliance_protection_active),
                state = step1State
            )

            ProvisioningStepItem(
                icon = Icons.Default.Stars,
                title = stringResource(R.string.permission_phone_calls),
                subtitle = stringResource(R.string.permission_phone_calls_desc),
                state = step2State
            )

            ProvisioningStepItem(
                icon = Icons.Default.Lock,
                title = stringResource(R.string.admin_submenu_security),
                subtitle = stringResource(R.string.provisioning_feature_1),
                state = step3State
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Animated Progress Bar
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp)),
                color = if (hasError) Color(0xFFE53935) else SuccessGreen,
                trackColor = AppSurfaceVariant
            )
        }

        // Footer: Completion Button, Error / Retry, or Progress
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            when {
                hasError -> {
                    Elevated3DButton(
                        onClick = { attemptCount++ },
                        style = Button3DStyle.Danger,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.compliance_retry),
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
                isDone -> {
                    Elevated3DButton(
                        onClick = onComplete,
                        style = Button3DStyle.Success,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.action_continue),
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
                else -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(
                            color = PrimaryBlueLight,
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.5.dp
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.compliance_finishing),
                            color = TextSecondary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProvisioningStepItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    state: ProvisioningStepState
) {
    val errorRed = Color(0xFFE53935)
    val isCompleted = state == ProvisioningStepState.SUCCESS
    val isFailed = state == ProvisioningStepState.FAILED
    val isRunning = state == ProvisioningStepState.RUNNING

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(
                    when {
                        isCompleted -> SuccessGreen.copy(alpha = 0.2f)
                        isFailed -> errorRed.copy(alpha = 0.2f)
                        isRunning -> PrimaryBlueLight.copy(alpha = 0.2f)
                        else -> AppSurfaceVariant
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = when {
                    isCompleted -> Icons.Default.CheckCircle
                    isFailed -> Icons.Default.Cancel
                    else -> icon
                },
                contentDescription = null,
                tint = when {
                    isCompleted -> SuccessGreen
                    isFailed -> errorRed
                    isRunning -> PrimaryBlueLight
                    else -> TextSecondary
                },
                modifier = Modifier.size(22.dp)
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (isCompleted || isRunning || isFailed) TextPrimary else TextSecondary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (isFailed) stringResource(R.string.compliance_step_failed) else subtitle,
                color = if (isFailed) errorRed else TextSecondary,
                fontSize = 12.sp
            )
        }
    }
}
