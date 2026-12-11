package org.calmaphone.app.features.sms

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect

/**
 * Play distribution: SMS is unsupported and its UI does not compile into Play builds.
 * If navigated to, returns back immediately.
 */
@Composable
fun SmsScreenEntry(onNavigateBack: () -> Unit) {
    LaunchedEffect(Unit) { onNavigateBack() }
}
