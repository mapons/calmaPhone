package org.calmaphone.app.features.sms

import androidx.compose.runtime.Composable

/**
 * Device Owner distribution: renders the fully-featured SMS inbox screen.
 */
@Composable
fun SmsScreenEntry(onNavigateBack: () -> Unit) {
    SmsScreen(onNavigateBack = onNavigateBack)
}
