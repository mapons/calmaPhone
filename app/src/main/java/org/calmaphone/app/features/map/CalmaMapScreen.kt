package org.calmaphone.app.features.map

import android.content.Context
import android.content.Intent
import android.net.Uri
import org.calmaphone.app.core.designsystem.SeniorBannerStyle
import org.calmaphone.app.core.designsystem.showSeniorBanner
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.TextSize
import androidx.compose.ui.res.stringResource
import org.calmaphone.app.R

/**
 * Senior Map App Screen (Calma Map).
 *
 * Provides two giant high-contrast buttons:
 * 1. "Where am I?": Opens maps at current location without requiring location permissions
 *    in the launcher (delegates to external maps app which handles its own GPS permissions).
 * 2. "How do I get home": Starts guided route towards configured home address.
 *
 * Clean senior UX: no back arrow in header and no bottom return button.
 */
@Composable
fun CalmaMapScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    homeAddressOverride: String? = null,
    onOpenMap: (Context) -> Unit = { openCurrentLocationMap(it) },
    onNavigateHome: (Context, String) -> Unit = { ctx, addr -> navigateToAddress(ctx, addr) }
) {
    val context = LocalContext.current
    val homeAddressState = LocalAppContainer.current.pinSecurityManager.userIdentityAddress.collectAsState(initial = "")
    val homeAddress = homeAddressOverride ?: homeAddressState.value

    var showAddressNotConfiguredDialog by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()

    BackHandler {
        onNavigateBack()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppBackground)
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .verticalScroll(scrollState),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Header (clean, without back arrow)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 20.dp)
        ) {
            Text(
                text = stringResource(R.string.home_tile_map),
                color = TextPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.Black
            )
            Text(
                text = stringResource(R.string.map_subtitle),
                color = TextSecondary,
                fontSize = TextSize.label
            )
        }

        // Two Giant Main Action Buttons
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // BUTTON 1: WHERE AM I (stringResource(R.string.map_where_am_i))
            Elevated3DButton(
                onClick = {
                    onOpenMap(context)
                },
                style = Button3DStyle.Primary,
                height = 105.dp,
                shape = RoundedCornerShape(26.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.LocationOn,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(44.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column {
                    Text(
                        text = stringResource(R.string.map_where_am_i),
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = stringResource(R.string.map_where_am_i_subtitle),
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

            // BUTTON 2: HOW TO GO HOME (stringResource(R.string.map_how_to_get_home))
            Elevated3DButton(
                onClick = {
                    val address = homeAddress.trim()
                    if (address.isBlank()) {
                        showAddressNotConfiguredDialog = true
                    } else {
                        onNavigateHome(context, address)
                    }
                },
                style = Button3DStyle.Success,
                height = 105.dp,
                shape = RoundedCornerShape(26.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.Navigation,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(44.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column {
                    Text(
                        text = stringResource(R.string.map_how_to_get_home),
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        // S-23: the whole address on up to two lines at 18 sp; take(24) cut it
                        // mid-word at 14 sp.
                        text = if (homeAddress.isNotBlank()) homeAddress else stringResource(R.string.map_how_to_get_home_subtitle),
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }

    if (showAddressNotConfiguredDialog) {
        // S-10: SeniorDialog (64 dp button, senior type sizes) instead of a Material AlertDialog
        // with a 44 dp button and 13 sp label.
        org.calmaphone.app.core.designsystem.SeniorDialog(
            title = stringResource(R.string.map_address_not_set),
            message = stringResource(R.string.map_address_not_set_explanation),
            confirmLabel = stringResource(R.string.common_understood),
            onConfirm = { showAddressNotConfiguredDialog = false },
            onDismiss = { showAddressNotConfiguredDialog = false }
        )
    }
}

/**
 * Launches external map application centered on the user's current location.
 * Relies on the external map app's own location permissions, requiring ZERO location
 * permissions in CalmaLauncher itself.
 */
private fun openCurrentLocationMap(context: Context) {
    // 1. Google Maps app with "my location" query (centers on user's GPS position)
    try {
        val gmmIntentUri = Uri.parse("geo:0,0?q=my+location")
        val mapIntent = Intent(Intent.ACTION_VIEW, gmmIntentUri).apply {
            setPackage("com.google.android.apps.maps")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(mapIntent)
        return
    } catch (e: Exception) {
        android.util.Log.d("CalmaMapScreen", "Google Maps direct launch failed, trying web map intent", e)
    }

    // 2. Official Google Maps URL action=map (auto-centers on user's current location)
    try {
        val mapsUrl = Uri.parse("https://www.google.com/maps/@?api=1&map_action=map")
        val webMapIntent = Intent(Intent.ACTION_VIEW, mapsUrl).apply {
            setPackage("com.google.android.apps.maps")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(webMapIntent)
        return
    } catch (e: Exception) {
        android.util.Log.d("CalmaMapScreen", "Official Google Maps URL launch failed, trying generic geo intent", e)
    }

    // 3. Any installed map application via generic geo URI
    try {
        val genericIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=my+location")).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(genericIntent)
        return
    } catch (e: Exception) {
        android.util.Log.d("CalmaMapScreen", "Generic geo intent launch failed, trying browser fallback", e)
    }

    // 4. Web browser fallback to Google Maps
    try {
        val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/@?api=1&map_action=map")).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(browserIntent)
    } catch (e: Exception) {
        android.util.Log.w("CalmaMapScreen", "Browser fallback for map also failed", e)
        context.showSeniorBanner(R.string.map_no_maps_app, style = SeniorBannerStyle.Warning)
    }
}

/**
 * Starts turn-by-turn navigation towards the given address using walking mode.
 */
private fun navigateToAddress(context: Context, address: String) {
    try {
        val navUri = Uri.parse("google.navigation:q=${Uri.encode(address)}&mode=w")
        val mapIntent = Intent(Intent.ACTION_VIEW, navUri).apply {
            setPackage("com.google.android.apps.maps")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(mapIntent)
    } catch (_: Exception) {
        try {
            val genericNavUri = Uri.parse("google.navigation:q=${Uri.encode(address)}&mode=w")
            val mapIntent = Intent(Intent.ACTION_VIEW, genericNavUri).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(mapIntent)
        } catch (_: Exception) {
            try {
                val webNavUri = Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${Uri.encode(address)}&travelmode=walking")
                context.startActivity(Intent(Intent.ACTION_VIEW, webNavUri).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                })
            } catch (_: Exception) {
                context.showSeniorBanner(R.string.map_navigation_failed, style = SeniorBannerStyle.Error)
            }
        }
    }
}
