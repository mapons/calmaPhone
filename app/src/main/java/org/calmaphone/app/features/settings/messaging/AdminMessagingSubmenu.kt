package org.calmaphone.app.features.settings.messaging

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.scrollIndicatorColumn
import org.calmaphone.app.core.policy.Distribution
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.TextSize
import org.calmaphone.app.features.settings.components.AdminSwitchRow
import org.calmaphone.app.features.settings.components.GatedFeatureCard
import org.calmaphone.app.features.settings.viewmodel.AdminMessagingViewModel
import kotlinx.coroutines.launch

/**
 * T-312: the caregiver's "Messages and WhatsApp" screen. It turns on the apps that carry
 * messages (Calma SMS where the distribution ships it, Calma WA) and holds what used to live
 * behind Calma WA's gear: the video and voice call buttons and the note on automatic hang-up.
 *
 * Not reachable from the admin menu yet; T-314 wires it in and removes "Integrated apps". The
 * call switches write through [AdminMessagingViewModel]; the feature cards use the
 * `FeatureStateManager`.
 *
 * @param smsSupported whether the SMS card is offered. It defaults to the distribution flag
 *   (the Google Play build cannot ship the SMS app); tests pass it to cover both values.
 */
@Composable
fun AdminMessagingSubmenu(
    modifier: Modifier = Modifier,
    onRequestActivationFlow: (String) -> Unit = {},
    smsSupported: Boolean = Distribution.SMS_FEATURE_SUPPORTED,
    viewModel: AdminMessagingViewModel? = null
) {
    val context = LocalContext.current
    val effectiveViewModel = viewModel ?: viewModel(
        factory = AdminMessagingViewModel.provideFactory(context.applicationContext as Application)
    )
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .scrollIndicatorColumn(scrollState)
            .verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (smsSupported) {
            GatedFeatureCard(
                featureId = "feature_custom_sms",
                title = stringResource(R.string.integrated_sms_title),
                description = stringResource(R.string.integrated_sms_desc),
                icon = Icons.Default.Sms,
                iconTint = PrimaryBlueLight,
                onRequestActivationFlow = onRequestActivationFlow
            )
        }
        GatedFeatureCard(
            featureId = "feature_calma_wa",
            title = stringResource(R.string.integrated_calmawa_title),
            description = stringResource(R.string.integrated_calmawa_desc),
            icon = Icons.AutoMirrored.Filled.Chat,
            iconTint = SuccessGreen,
            onRequestActivationFlow = onRequestActivationFlow
        )
        CalmaWaCallsCard(effectiveViewModel)
        Spacer(modifier = Modifier.height(20.dp))
    }
}

/**
 * The admin menu entry's title, so the menu (T-314) and this screen name it the same way. Not a
 * `const`: R ids are not compile-time constants in this module, and a `const val` read from another
 * file compiled to a getter that does not exist (NoSuchMethodError at runtime).
 */
object AdminMessagingTexts {
    val TITLE_RES: Int = R.string.messaging_submenu_title
}

/** The Calma WA call buttons and the explanation of what happens to a call left running. */
@Composable
private fun CalmaWaCallsCard(viewModel: AdminMessagingViewModel) {
    val scope = rememberCoroutineScope()
    val videoCalls by viewModel.videoCallsEnabled.collectAsState()
    val audioCalls by viewModel.audioCallsEnabled.collectAsState()
    val switchColors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = SuccessGreen)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(AppSurface)
            .border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
            .padding(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AdminSwitchRow(
                title = stringResource(R.string.calmawa_config_videocalls_title),
                description = stringResource(R.string.calmawa_config_videocalls_desc),
                checked = videoCalls,
                onCheckedChange = { scope.launch { viewModel.setCalmaWaVideoCallsEnabled(it) } },
                icon = Icons.Default.Videocam,
                iconTint = SuccessGreen,
                colors = switchColors
            )
            AdminSwitchRow(
                title = stringResource(R.string.calmawa_config_audiocalls_title),
                description = stringResource(R.string.calmawa_config_audiocalls_desc),
                checked = audioCalls,
                onCheckedChange = { scope.launch { viewModel.setCalmaWaAudioCallsEnabled(it) } },
                icon = Icons.Default.Call,
                iconTint = SuccessGreen,
                colors = switchColors
            )
            HorizontalDivider(color = Color(0x22FFFFFF))
            Text(
                text = stringResource(R.string.calmawa_config_autohangup_header),
                color = TextPrimary,
                fontSize = TextSize.caregiverFloor,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(R.string.calmawa_config_autohangup_explanation),
                color = TextSecondary,
                fontSize = TextSize.MINIMUM_CAREGIVER,
                lineHeight = TextSize.MINIMUM_CAREGIVER * 1.25f
            )
        }
    }
}
