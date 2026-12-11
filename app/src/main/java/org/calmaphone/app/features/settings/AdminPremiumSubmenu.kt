package org.calmaphone.app.features.settings

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.R
import org.calmaphone.app.core.admin.KioskGate
import org.calmaphone.app.core.contracts.IEntitlementManager
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.designsystem.scrollIndicatorColumn
import org.calmaphone.app.core.licensing.ActivationCodeVerifier
import org.calmaphone.app.core.licensing.model.BillingSnapshot
import org.calmaphone.app.core.licensing.model.EntitlementState
import org.calmaphone.app.core.licensing.model.PremiumProduct
import org.calmaphone.app.core.licensing.model.PremiumSource
import org.calmaphone.app.core.licensing.model.PurchaseLaunchResult
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.DangerRedLight
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/**
 * The caregiver's Premium screen (M-06): where the device stands, and the ways to unlock it.
 *
 * Google Play first, because it is the path for a phone with a Google account. The activation code
 * is the path for a provisioned kiosk without one. In the Play distribution it is offered only once
 * the store itself reports that billing is impossible on this phone (or a code is already active,
 * so it can be removed): Google Play's payments policy forbids steering users to any other way of
 * paying, and an always-visible "ask support for a code" card reads exactly like that. The kiosk
 * distribution shows it unconditionally (`Distribution.ACTIVATION_CODE_ALWAYS_OFFERED`).
 */
@Composable
fun AdminPremiumSubmenu(
    entitlementManager: IEntitlementManager,
    premiumFeatureTitles: List<String>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    val state by entitlementManager.state.collectAsState()
    val billing by entitlementManager.billing.collectAsState()

    var products by remember { mutableStateOf<List<PremiumProduct>?>(null) }
    var purchaseError by remember { mutableStateOf<String?>(null) }

    var codeInput by remember { mutableStateOf("") }
    var codeMessage by remember { mutableStateOf<Pair<Int, Boolean>?>(null) }

    LaunchedEffect(billing.isResolved) {
        if (billing is BillingSnapshot.Ready) {
            products = entitlementManager.availableProducts()
        } else if (billing is BillingSnapshot.Unavailable) {
            products = emptyList()
        }
    }

    val premiumByCode = (state as? EntitlementState.Premium)?.source == PremiumSource.ACTIVATION_CODE
    val offerActivationCode = org.calmaphone.app.core.policy.Distribution.ACTIVATION_CODE_ALWAYS_OFFERED ||
        (billing as? BillingSnapshot.Unavailable)?.playBillingMissing == true ||
        premiumByCode

    Column(
        modifier = Modifier
            .fillMaxSize()
            .scrollIndicatorColumn(scrollState)
            .verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // --- Status ----------------------------------------------------------------------------
        PremiumCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val (icon, tint) = statusVisual(state)
                Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(30.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = stringResource(R.string.admin_submenu_premium),
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = statusText(state),
                        color = tint,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = stringResource(R.string.premium_includes_heading),
                color = TextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            if (premiumFeatureTitles.isEmpty()) {
                Text(
                    text = stringResource(R.string.premium_includes_empty),
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            } else {
                premiumFeatureTitles.forEach { title ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = SuccessGreen,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // --- What changes when trial ends (MZ-03, T-190) ----------------------------------------
        var showWhatChanges by remember { mutableStateOf(false) }
        PremiumCard {
            Elevated3DButton(
                onClick = { showWhatChanges = !showWhatChanges },
                style = Button3DStyle.Surface,
                height = 48.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Info, null, tint = PrimaryBlueLight, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.trial_what_changes_button),
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            if (showWhatChanges) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.trial_what_changes_title),
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.trial_what_changes_body),
                    color = TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }
        }

        // --- Google Play -----------------------------------------------------------------------
        PremiumCard {
            SectionHeading(Icons.Default.ShoppingCart, stringResource(R.string.premium_buy_heading))
            Text(
                text = stringResource(R.string.premium_buy_desc),
                color = TextSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 6.dp, bottom = 12.dp)
            )

            when (val snapshot = billing) {
                BillingSnapshot.Resolving -> {
                    Text(
                        text = stringResource(R.string.premium_play_loading),
                        color = TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                is BillingSnapshot.Unavailable -> {
                    // T-214: "no Google account" only when the store said so; a network or service
                    // hiccup is something to retry, not a reason to sign in.
                    val notice = if (snapshot.playBillingMissing) R.string.premium_play_unavailable
                    else R.string.premium_play_unreachable
                    NoticeBox(text = stringResource(notice), color = WarningAmber)
                }
                is BillingSnapshot.Ready -> {
                    val list = products
                    when {
                        list == null -> Text(
                            text = stringResource(R.string.premium_play_loading),
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                        list.isEmpty() -> Text(
                            text = stringResource(R.string.premium_play_no_products),
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                        else -> list.forEach { product ->
                            Elevated3DButton(
                                onClick = {
                                    purchaseError = null
                                    // The admin console is always hosted by an Activity; the
                                    // null branch exists only to satisfy the type.
                                    val activity = context.findActivity() ?: return@Elevated3DButton
                                    // The purchase sheet belongs to the Play Store, which lock
                                    // task would keep off the screen.
                                    KioskGate.releaseForSystemScreen(activity)
                                    when (val launch = entitlementManager.purchase(activity, product)) {
                                        PurchaseLaunchResult.Launched -> Unit
                                        is PurchaseLaunchResult.Failed -> purchaseError = launch.reason
                                    }
                                },
                                style = Button3DStyle.Success,
                                height = 54.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                            ) {
                                Icon(Icons.Default.ShoppingCart, null, tint = Color.White, modifier = Modifier.size(22.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.premium_buy_button, product.title, product.formattedPrice),
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }
                    }
                }
            }

            purchaseError?.let { reason ->
                Spacer(modifier = Modifier.height(8.dp))
                NoticeBox(text = stringResource(R.string.premium_purchase_failed, reason), color = DangerRedLight)
            }

            var restoring by remember { mutableStateOf(false) }
            Spacer(modifier = Modifier.height(8.dp))
            Elevated3DButton(
                onClick = {
                    if (restoring) return@Elevated3DButton
                    restoring = true
                    scope.launch {
                        // Awaits the store's answer, then reports what actually happened: the toast
                        // used to fire before Google Play had replied, under a card still reading
                        // Expired.
                        val restored = try {
                            entitlementManager.restorePurchases()
                        } finally {
                            restoring = false
                        }
                        Toast.makeText(
                            context,
                            if (restored) R.string.premium_restore_done else R.string.premium_restore_nothing,
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                style = Button3DStyle.Surface,
                height = 48.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Refresh, null, tint = TextPrimary, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.premium_restore_button),
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // --- Activation code -------------------------------------------------------------------
        if (offerActivationCode) PremiumCard {
            SectionHeading(Icons.Default.Key, stringResource(R.string.premium_code_heading))
            Text(
                text = stringResource(R.string.premium_code_desc),
                color = TextSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.premium_device_id_label, entitlementManager.deviceId),
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Elevated3DButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("device_id", entitlementManager.deviceId))
                        Toast.makeText(context, R.string.premium_device_id_copied, Toast.LENGTH_SHORT).show()
                    },
                    style = Button3DStyle.Surface,
                    height = 44.dp
                ) {
                    Icon(Icons.Default.ContentCopy, null, tint = TextPrimary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.premium_device_id_copy),
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (!entitlementManager.acceptsActivationCodes) {
                NoticeBox(text = stringResource(R.string.premium_code_not_supported), color = WarningAmber)
            } else {
                OutlinedTextField(
                    value = codeInput,
                    onValueChange = { codeInput = it; codeMessage = null },
                    placeholder = { Text(stringResource(R.string.premium_code_hint), color = TextSecondary) },
                    singleLine = false,
                    minLines = 2,
                    maxLines = 4,
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        color = TextPrimary
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PrimaryBlueLight,
                        unfocusedBorderColor = Color(0x33FFFFFF),
                        cursorColor = PrimaryBlueLight,
                        focusedContainerColor = AppSurfaceVariant,
                        unfocusedContainerColor = AppSurfaceVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                Elevated3DButton(
                    onClick = {
                        scope.launch {
                            val verdict = entitlementManager.redeemActivationCode(codeInput)
                            codeMessage = when (verdict) {
                                is ActivationCodeVerifier.Result.Valid -> R.string.premium_code_ok to true
                                is ActivationCodeVerifier.Result.Invalid -> when (verdict.reason) {
                                    ActivationCodeVerifier.Reason.WRONG_DEVICE -> R.string.premium_code_wrong_device
                                    ActivationCodeVerifier.Reason.EXPIRED -> R.string.premium_code_expired
                                    ActivationCodeVerifier.Reason.REVOKED -> R.string.premium_code_revoked
                                    ActivationCodeVerifier.Reason.NO_PUBLIC_KEY -> R.string.premium_code_not_supported
                                    else -> R.string.premium_code_invalid
                                } to false
                            }
                            if (verdict is ActivationCodeVerifier.Result.Valid) codeInput = ""
                        }
                    },
                    style = Button3DStyle.Primary,
                    enabled = codeInput.isNotBlank(),
                    height = 50.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Key, null, tint = Color.White, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.premium_code_apply),
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Black
                    )
                }

                codeMessage?.let { (res, ok) ->
                    Spacer(modifier = Modifier.height(8.dp))
                    NoticeBox(text = stringResource(res), color = if (ok) SuccessGreen else DangerRedLight)
                }

                val activeState = state
                if (activeState is EntitlementState.Premium && activeState.source == PremiumSource.ACTIVATION_CODE) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Elevated3DButton(
                        onClick = { scope.launch { entitlementManager.clearActivationCode() } },
                        style = Button3DStyle.Surface,
                        height = 44.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.premium_code_remove),
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // --- Bought elsewhere ------------------------------------------------------------------
        PremiumCard {
            SectionHeading(Icons.Default.WorkspacePremium, stringResource(R.string.premium_other_phone_heading))
            Text(
                text = stringResource(R.string.premium_other_phone_desc),
                color = TextSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(top = 6.dp)
            )
            if (offerActivationCode) {
                Text(
                    text = stringResource(R.string.premium_other_phone_code_hint),
                    color = TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun PremiumCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(AppSurface)
            .border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
            .padding(16.dp)
    ) {
        Column(content = content)
    }
}

@Composable
private fun SectionHeading(icon: ImageVector, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(imageVector = icon, contentDescription = null, tint = PrimaryBlueLight, modifier = Modifier.size(24.dp))
        Spacer(modifier = Modifier.width(10.dp))
        Text(text = title, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun NoticeBox(text: String, color: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = 0.12f))
            .border(1.5.dp, color, RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Text(text = text, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 18.sp)
    }
}

@Composable
private fun statusVisual(state: EntitlementState): Pair<ImageVector, Color> = when (state) {
    is EntitlementState.Premium -> Icons.Default.WorkspacePremium to SuccessGreen
    is EntitlementState.Trial -> Icons.Default.WorkspacePremium to PrimaryBlueLight
    EntitlementState.Expired -> Icons.Default.Lock to WarningAmber
    EntitlementState.TrialNotStarted, EntitlementState.Unknown -> Icons.Default.WorkspacePremium to TextSecondary
}

/** The one-line verdict shown in the status card and, in short form, on the admin menu card. */
@Composable
fun statusText(state: EntitlementState): String = when (state) {
    EntitlementState.Unknown -> stringResource(R.string.premium_status_checking)
    EntitlementState.TrialNotStarted -> stringResource(R.string.premium_status_trial_not_started)
    is EntitlementState.Trial -> stringResource(R.string.premium_status_trial, state.remainingDays)
    EntitlementState.Expired -> stringResource(R.string.premium_status_expired)
    is EntitlementState.Premium -> when (state.source) {
        PremiumSource.GOOGLE_PLAY -> stringResource(R.string.premium_status_premium_play)
        PremiumSource.ACTIVATION_CODE -> {
            val until = state.expiresAt
            if (until == null) {
                stringResource(R.string.premium_status_premium_code)
            } else {
                stringResource(
                    R.string.premium_status_premium_code_until,
                    DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(until))
                )
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is android.content.ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
