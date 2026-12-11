package org.calmaphone.app.features.settings.emergency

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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.scrollIndicatorColumn
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.features.settings.viewmodel.AdminEmergencyViewModel

/**
 * T-311: the caregiver's "Emergency" screen. It gathers what a caregiver sets up for a bad day:
 * the SOS switch, the people SOS and the details card name, Calma ID (name and home address) and
 * Calma Map, which navigates to that address.
 *
 * Not reachable from the admin menu yet; T-314 wires it in and removes the places these settings
 * used to live. Every write goes through [AdminEmergencyViewModel].
 */
@Composable
fun AdminEmergencySubmenu(
    modifier: Modifier = Modifier,
    onRequestActivationFlow: (String) -> Unit = {},
    viewModel: AdminEmergencyViewModel? = null
) {
    val context = LocalContext.current
    val effectiveViewModel = viewModel ?: viewModel(
        factory = AdminEmergencyViewModel.provideFactory(context.applicationContext as Application)
    )
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .scrollIndicatorColumn(scrollState)
            .verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SosButtonCard(effectiveViewModel)
        EmergencyContactsCard(effectiveViewModel)
        IdentityCard(effectiveViewModel, onRequestActivationFlow)
        CalmaMapCard(effectiveViewModel, onRequestActivationFlow)
        Spacer(modifier = Modifier.height(20.dp))
    }
}

/**
 * The admin menu entry's title, so the menu (T-314) and this screen name it the same way. Not a
 * `const`: R ids are not compile-time constants in this module, and a `const val` read from another
 * file compiled to a getter that does not exist (NoSuchMethodError at runtime).
 */
object AdminEmergencyTexts {
    val TITLE_RES: Int = R.string.emergency_submenu_title
}

/** The rounded surface every block of the screen sits on; [highlight] tints the border. */
@Composable
internal fun EmergencyCard(
    modifier: Modifier = Modifier,
    highlight: Color? = null,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(AppSurface)
            .border(1.5.dp, highlight ?: Color(0x33FFFFFF), RoundedCornerShape(18.dp))
            .padding(16.dp)
    ) {
        content()
    }
}
