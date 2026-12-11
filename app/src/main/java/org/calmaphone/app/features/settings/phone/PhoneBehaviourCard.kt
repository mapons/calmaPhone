package org.calmaphone.app.features.settings.phone

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.provider.ContactsContract
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.R
import org.calmaphone.app.core.admin.KioskGate
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.util.runCatchingNonCancellation
import org.calmaphone.app.features.settings.components.AdminSwitchRow
import org.calmaphone.app.features.settings.viewmodel.AdminPhoneViewModel
import kotlinx.coroutines.launch

/**
 * How the Phone and Contacts apps behave for the senior (only favourites, dialling from the
 * keypad, adding contacts), plus the button that opens the phone's own address book so the
 * caregiver can manage the contacts there.
 */
@Composable
fun PhoneBehaviourCard(viewModel: AdminPhoneViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val onlyFavorites by viewModel.onlyFavorites.collectAsState()
    val keypadDialEnabled by viewModel.keypadDialEnabled.collectAsState()
    val addContactEnabled by viewModel.addContactEnabled.collectAsState()
    val switchColors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = SuccessGreen)

    PhoneCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            AdminSwitchRow(
                title = stringResource(R.string.phone_config_favourites_only),
                description = stringResource(R.string.phone_config_favourites_only_desc),
                checked = onlyFavorites,
                onCheckedChange = { scope.launch { viewModel.setOnlyFavorites(it) } },
                icon = Icons.Default.Star,
                colors = switchColors
            )
            AdminSwitchRow(
                title = stringResource(R.string.phone_config_keypad),
                description = stringResource(R.string.phone_config_keypad_desc),
                checked = keypadDialEnabled,
                onCheckedChange = { scope.launch { viewModel.setKeypadDialEnabled(it) } },
                icon = Icons.Default.Dialpad,
                colors = switchColors
            )
            AdminSwitchRow(
                title = stringResource(R.string.contacts_allow_add_title),
                description = stringResource(R.string.contacts_allow_add_detail),
                checked = addContactEnabled,
                onCheckedChange = { scope.launch { viewModel.setAddContactEnabled(it) } },
                icon = Icons.Default.PersonAdd,
                colors = switchColors
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.contacts_device_book_title),
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.settings_contacts_mgmt_desc),
                    color = TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }
            Elevated3DButton(
                onClick = { openSystemContacts(context) },
                style = Button3DStyle.Success,
                height = 56.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.People, null, tint = Color.White, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.contacts_manage_action),
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }
    }
}

/**
 * Opens the phone's own contacts app. Lock task is released first, because a kiosk would
 * otherwise block the screen silently; it is re-armed when this launcher resumes.
 */
private fun openSystemContacts(context: Context) {
    (context as? Activity)?.let { KioskGate.releaseForSystemScreen(it) }
    val opened = runCatchingNonCancellation("PhoneBehaviourCard", "Contacts URI could not be opened") {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.isSuccess
    if (opened) return

    val openedViaCategory = runCatchingNonCancellation("PhoneBehaviourCard", "Contacts app could not be opened") {
        context.startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_APP_CONTACTS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.isSuccess
    if (!openedViaCategory) {
        Toast.makeText(context, context.getString(R.string.contacts_open_book_failed), Toast.LENGTH_SHORT).show()
    }
}
