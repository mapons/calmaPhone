package org.calmaphone.app.features.identity

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import org.calmaphone.app.core.designsystem.SeniorBannerStyle
import org.calmaphone.app.core.designsystem.showSeniorBanner
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.core.data.EmergencyContact
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.designsystem.scrollIndicatorColumn
import org.calmaphone.app.core.telephony.CallHelper
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.ControlBorder
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.TextSize
import org.calmaphone.app.core.theme.WarningAmber
import androidx.compose.ui.res.stringResource
import org.calmaphone.app.R

/**
 * Senior User Identity Screen (Calma ID).
 *
 * Displays user vital information in case of loss, emergency or disorientation:
 * - User name ("Who am I?")
 * - Home address with one-touch map navigation
 * - Emergency family contacts with 1-touch calling buttons
 */
@Composable
fun UserIdentityScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    userNameOverride: String? = null,
    userAddressOverride: String? = null,
    emergencyContactsOverride: List<EmergencyContact>? = null,
    onCallContact: ((String) -> Unit)? = null,
    onViewMap: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    val pinManager = LocalAppContainer.current.pinSecurityManager

    val userNameState by pinManager.userIdentityName.collectAsState(initial = "")
    val userAddressState by pinManager.userIdentityAddress.collectAsState(initial = "")
    val userContactsJsonState by pinManager.userIdentityContactsJson.collectAsState(initial = "[]")

    val userName = userNameOverride ?: userNameState
    val userAddress = userAddressOverride ?: userAddressState
    val emergencyContacts = emergencyContactsOverride ?: remember(userContactsJsonState) {
        EmergencyContact.listFromJson(userContactsJsonState)
    }

    val scrollState = rememberScrollState()

    BackHandler {
        onNavigateBack()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppBackground)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .scrollIndicatorColumn(scrollState)
            .verticalScroll(scrollState)
    ) {
        // Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp)
        ) {
            Text(
                text = stringResource(R.string.home_tile_identity),
                color = TextPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.Black
            )
            Text(
                text = stringResource(R.string.identity_subtitle),
                color = TextSecondary,
                fontSize = 18.sp
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // CARD 1: User Name ("WHO AM I?")
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(AppSurface)
                .border(1.dp, ControlBorder, RoundedCornerShape(22.dp))
                .padding(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(PrimaryBlueLight.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = PrimaryBlueLight,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Spacer(modifier = Modifier.width(16.dp))

                Column {
                    Text(
                        text = stringResource(R.string.identity_my_name_label),
                        color = TextSecondary,
                        fontSize = TextSize.label,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = userName.ifBlank { stringResource(R.string.identity_no_name_set) },
                        color = TextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // CARD 2: Home Address ("MY HOME")
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(AppSurface)
                .border(1.dp, ControlBorder, RoundedCornerShape(22.dp))
                .padding(18.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(WarningAmber.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Home,
                            contentDescription = null,
                            tint = WarningAmber,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(14.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.identity_my_address_label),
                            color = TextSecondary,
                            fontSize = TextSize.label,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Text(
                            text = userAddress.ifBlank { stringResource(R.string.identity_no_address_set) },
                            color = TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (userAddress.isNotBlank()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Elevated3DButton(
                        onClick = {
                            if (onViewMap != null) {
                                onViewMap(userAddress)
                            } else {
                                try {
                                    val uri = Uri.parse("geo:0,0?q=${Uri.encode(userAddress)}")
                                    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                    }
                                    context.startActivity(intent)
                                } catch (e: Exception) {
                                    // Web fallback, guarded too: with no maps app AND no browser the
                                    // unguarded second startActivity threw ActivityNotFoundException
                                    // and took the launcher down on a senior screen.
                                    try {
                                        val webUri = Uri.parse("https://www.google.com/maps/search/?api=1&query=${Uri.encode(userAddress)}")
                                        context.startActivity(Intent(Intent.ACTION_VIEW, webUri).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK })
                                    } catch (e2: Exception) {
                                        context.showSeniorBanner(R.string.map_no_maps_app, style = SeniorBannerStyle.Warning)
                                    }
                                }
                            }
                        },
                        style = Button3DStyle.Primary,
                        height = 56.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Map, null, tint = Color.White, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.identity_view_home_on_map), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // CARD 3: Emergency / Family contacts
        Text(
            text = stringResource(R.string.identity_call_in_need_label),
            color = TextSecondary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.sp
        )

        Spacer(modifier = Modifier.height(8.dp))

        if (emergencyContacts.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(AppSurfaceVariant)
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.identity_no_contacts),
                    color = TextSecondary,
                    fontSize = 18.sp,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                emergencyContacts.forEach { contact ->
                    EmergencyContactRow(
                        contact = contact,
                        onCall = {
                            if (onCallContact != null) {
                                onCallContact(contact.phoneNumber)
                            } else {
                                CallHelper.placeCall(context, contact.phoneNumber)
                            }
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun EmergencyContactRow(
    contact: EmergencyContact,
    onCall: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(AppSurface)
            .border(1.dp, ControlBorder, RoundedCornerShape(22.dp))
            .padding(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Name and relationship
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = contact.name,
                    color = TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Black
                )
                if (contact.relationship.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(WarningAmber.copy(alpha = 0.2f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = contact.relationship.uppercase(),
                            color = WarningAmber,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }

            // Highlighted full phone number
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(AppSurfaceVariant)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Phone,
                    contentDescription = null,
                    tint = PrimaryBlueLight,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = contact.phoneNumber,
                    // F-03: on AppSurfaceVariant, which is near-white in the light theme. This is
                    // the number a stranger reads off the screen to call the family; it cannot be
                    // white on white.
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )
            }

            // Full-width CALL button
            Elevated3DButton(
                onClick = onCall,
                style = Button3DStyle.Success,
                // S-23: the emergency CALL button at the senior target size (was 54 dp / 16 sp).
                height = 64.dp,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Call, null, tint = Color.White, modifier = Modifier.size(28.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(stringResource(R.string.keypad_call_action), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black)
            }
        }
    }
}
