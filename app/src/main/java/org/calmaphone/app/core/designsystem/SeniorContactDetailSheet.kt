package org.calmaphone.app.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import org.calmaphone.app.R
import org.calmaphone.app.core.data.SeniorContactEntry
import org.calmaphone.app.core.theme.AppSurfaceVariant
import org.calmaphone.app.core.theme.SuccessGreenLight
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.TextSize

/**
 * Standard contact card detail sheet (S-05, T-201).
 * Tap opens the contact card everywhere; the card's primary button calls.
 */
@Composable
fun SeniorContactDetailSheet(
    contact: SeniorContactEntry,
    isCalmaWaEnabled: Boolean,
    onCallPhone: () -> Unit,
    modifier: Modifier = Modifier,
    isCalmaWaPremiumLocked: Boolean = false,
    isCalmaWaDegraded: Boolean = false,
    isCalmaWaVideoCallsEnabled: Boolean = true,
    onWhatsAppCall: (() -> Unit)? = null,
    onWhatsAppVideo: (() -> Unit)? = null
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .scrollIndicatorColumn(scrollState)
            .verticalScroll(scrollState),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Large Photo / Avatar
        Box(
            modifier = Modifier
                .size(110.dp)
                .clip(CircleShape)
                .background(AppSurfaceVariant)
                .border(3.dp, SuccessGreenLight, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (contact.photoUri != null) {
                AsyncImage(
                    model = contact.photoUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = contact.name.take(1).uppercase(),
                    color = TextPrimary,
                    fontSize = 48.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Large Name & Phone
        Text(
            text = contact.name,
            color = TextPrimary,
            fontSize = 28.sp,
            fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = contact.phoneNumber,
            color = TextSecondary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(28.dp))

        // Option 1: Main Cellular Call Button (ALWAYS FIRST)
        Elevated3DButton(
            onClick = onCallPhone,
            style = Button3DStyle.Success,
            height = 68.dp,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Default.Call,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(30.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.contacts_call_phone_action),
                color = Color.White,
                fontSize = TextSize.label,
                fontWeight = FontWeight.Black
            )
        }

        if (isCalmaWaEnabled && onWhatsAppCall != null) {
            if (isCalmaWaVideoCallsEnabled && !isCalmaWaPremiumLocked && !isCalmaWaDegraded && onWhatsAppVideo != null) {
                Spacer(modifier = Modifier.height(16.dp))

                // Option 2: WhatsApp Video Call
                Elevated3DButton(
                    onClick = onWhatsAppVideo,
                    style = Button3DStyle.Primary,
                    height = 64.dp,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.Videocam,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.contacts_whatsapp_video_action),
                        color = Color.White,
                        fontSize = TextSize.label,
                        fontWeight = FontWeight.Black
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Option 3: WhatsApp Audio Call / Chat
            Elevated3DButton(
                onClick = onWhatsAppCall,
                style = Button3DStyle.Surface,
                height = 60.dp,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Chat,
                    contentDescription = null,
                    tint = SuccessGreenLight,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.contacts_whatsapp_message_action),
                    color = contentColorFor3DStyle(Button3DStyle.Surface),
                    fontSize = TextSize.label,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
