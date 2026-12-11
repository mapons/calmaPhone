package org.calmaphone.app.features.settings.phone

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
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.scrollIndicatorColumn
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.PrimaryBlueLight
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.features.settings.components.GatedFeatureCard
import org.calmaphone.app.features.settings.viewmodel.AdminPhoneViewModel

/**
 * T-310: the caregiver's "Phone and contacts" screen. The Phone app is the address book (contact
 * list plus keypad) and the Contacts app is a near-duplicate list, so both are set up here:
 * the three app switches, how the apps behave, hands-free, and the incoming call filter.
 *
 * Not reachable from the admin menu yet; T-314 wires it in and removes the places these settings
 * used to live. Every write goes through [AdminPhoneViewModel].
 */
@Composable
fun AdminPhoneSubmenu(
    modifier: Modifier = Modifier,
    onRequestActivationFlow: (String) -> Unit = {},
    viewModel: AdminPhoneViewModel? = null
) {
    val context = LocalContext.current
    val effectiveViewModel = viewModel ?: viewModel(
        factory = AdminPhoneViewModel.provideFactory(context.applicationContext as Application)
    )

    // The call filter depends on a system role the caregiver may grant or revoke elsewhere.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) effectiveViewModel.refreshCallFilterOperationalState()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .scrollIndicatorColumn(scrollState)
            .verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        GatedFeatureCard(
            featureId = "feature_custom_phone",
            title = stringResource(R.string.integrated_phone_title),
            description = stringResource(R.string.integrated_phone_desc),
            icon = Icons.Default.Call,
            iconTint = SuccessGreen,
            onRequestActivationFlow = onRequestActivationFlow
        )
        GatedFeatureCard(
            featureId = "feature_incall_dialer",
            title = stringResource(R.string.integrated_incall_title),
            description = stringResource(R.string.integrated_incall_desc),
            icon = Icons.Default.PhoneInTalk,
            iconTint = PrimaryBlueLight,
            onRequestActivationFlow = onRequestActivationFlow
        )
        GatedFeatureCard(
            featureId = "feature_custom_contacts",
            title = stringResource(R.string.integrated_contacts_title),
            description = stringResource(R.string.integrated_contacts_desc),
            icon = Icons.Default.Person,
            iconTint = SuccessGreen,
            onRequestActivationFlow = onRequestActivationFlow
        )

        PhoneBehaviourCard(effectiveViewModel)
        HandsFreeCard(effectiveViewModel)
        CallFilterCard(effectiveViewModel)
        DoctorWindowCard(effectiveViewModel)
        AntiScamCard(effectiveViewModel)
        AutoAnswerCard(effectiveViewModel)
        Spacer(modifier = Modifier.height(20.dp))
    }
}

/**
 * The admin menu entry's title, so the menu (T-314) and this screen name it the same way. Not a
 * `const`: R ids are not compile-time constants in this module, and a `const val` read from another
 * file compiled to a getter that does not exist (NoSuchMethodError at runtime).
 */
object AdminPhoneTexts {
    val TITLE_RES: Int = R.string.phone_submenu_title
}

/** The rounded surface the blocks of this screen sit on. */
@Composable
internal fun PhoneCard(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(AppSurface)
            .border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
            .padding(16.dp)
    ) {
        content()
    }
}
