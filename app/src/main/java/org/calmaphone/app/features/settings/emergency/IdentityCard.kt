package org.calmaphone.app.features.settings.emergency

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.TextSize
import org.calmaphone.app.core.theme.WarningAmber
import org.calmaphone.app.features.settings.components.GatedFeatureCard
import org.calmaphone.app.features.settings.viewmodel.AdminEmergencyViewModel
import kotlinx.coroutines.launch

/**
 * Calma ID: the feature card that puts the user's details app on Home, and the two details it
 * shows, edited in place.
 *
 * The name and the address are an unsaved draft in the view model until the caregiver presses
 * save: one write for both fields, not one write per keystroke.
 */
@Composable
fun IdentityCard(
    viewModel: AdminEmergencyViewModel,
    onRequestActivationFlow: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val name by viewModel.identityName.collectAsState()
    val address by viewModel.identityAddress.collectAsState()
    val dirty by viewModel.identityDirty.collectAsState()

    GatedFeatureCard(
        featureId = "feature_user_identity",
        title = stringResource(R.string.integrated_identity_title),
        description = stringResource(R.string.integrated_identity_desc),
        icon = Icons.Default.Info,
        iconTint = PrimaryBlueLight,
        onRequestActivationFlow = onRequestActivationFlow
    )

    EmergencyCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.identity_config_explanation),
                color = TextSecondary,
                fontSize = TextSize.MINIMUM_CAREGIVER
            )
            OutlinedTextField(
                value = name,
                onValueChange = viewModel::editIdentityName,
                label = { Text(stringResource(R.string.identity_config_full_name)) },
                singleLine = true,
                colors = identityFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = address,
                onValueChange = viewModel::editIdentityAddress,
                label = { Text(stringResource(R.string.identity_config_home_address)) },
                maxLines = 3,
                colors = identityFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            Elevated3DButton(
                onClick = {
                    scope.launch { viewModel.saveIdentity() }
                    Toast.makeText(context, context.getString(R.string.emergency_identity_saved), Toast.LENGTH_SHORT).show()
                },
                enabled = dirty,
                style = Button3DStyle.Success,
                height = 56.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    stringResource(R.string.common_save),
                    color = Color.White,
                    fontSize = TextSize.label,
                    fontWeight = FontWeight.Black
                )
            }
        }
    }
}

/** Calma Map: the feature card, and the home address it navigates to (or the lack of one). */
@Composable
fun CalmaMapCard(
    viewModel: AdminEmergencyViewModel,
    onRequestActivationFlow: (String) -> Unit
) {
    val homeAddress by viewModel.homeAddress.collectAsState()

    GatedFeatureCard(
        featureId = "feature_calma_map",
        title = stringResource(R.string.integrated_map_title),
        description = stringResource(R.string.integrated_map_desc),
        icon = Icons.Default.Navigation,
        iconTint = SuccessGreen,
        onRequestActivationFlow = onRequestActivationFlow
    )

    EmergencyCard {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.map_config_destination_header),
                color = TextPrimary,
                fontSize = TextSize.caregiverFloor,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = homeAddress.ifBlank { stringResource(R.string.map_config_no_home_address) },
                color = if (homeAddress.isNotBlank()) PrimaryBlueLight else WarningAmber,
                fontSize = TextSize.caregiverFloor,
                fontWeight = if (homeAddress.isNotBlank()) FontWeight.Medium else FontWeight.Bold
            )
        }
    }
}

@Composable
private fun identityFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = PrimaryBlueLight,
    unfocusedBorderColor = TextSecondary.copy(alpha = 0.5f),
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary
)
