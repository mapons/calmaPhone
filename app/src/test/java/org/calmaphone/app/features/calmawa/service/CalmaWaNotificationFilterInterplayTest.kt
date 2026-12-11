package org.calmaphone.app.features.calmawa.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.service.notification.StatusBarNotification
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import org.calmaphone.app.core.settings.SettingsCatalog
import org.calmaphone.app.core.settings.SettingsStore
import org.calmaphone.app.core.settings.dataStore
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T-305: the notification filter runs FIRST in [CalmaWaNotificationService.onNotificationPosted].
 * If it cancels a WhatsApp notification, Calma WA never sees it and the unread counts silently
 * break. These tests drive the real service flow with a real [SettingsStore].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalmaWaNotificationFilterInterplayTest {

    /** The real service, with a real store and the platform cancel call replaced by a recorder. */
    private class RecordingService(private val store: SettingsStore, base: Context) : CalmaWaNotificationService() {
        val cancelledKeys = mutableListOf<String>()

        init {
            attachBaseContext(base)
        }

        override val settingsStore: SettingsStore get() = store

        override fun isCalmaWaEnabled(): Boolean = store.now(SettingsCatalog.CALMA_WA_ENABLED)

        override fun cancelFiltered(key: String) {
            cancelledKeys += key
        }
    }

    private lateinit var context: Context
    private lateinit var store: SettingsStore
    private lateinit var service: RecordingService

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        runBlocking { context.dataStore.edit { it.clear() } }
        store = SettingsStore(context)
        CalmaWaNotificationService.resetKeywordFallbackCountForTesting()
        CalmaWaNotificationService.clearAllCounts()
        CalmaWaNotificationService.clearActiveCallState("test setup")
        service = RecordingService(store, context)
    }

    @After
    fun tearDown() {
        CalmaWaNotificationService.clearAllCounts()
        CalmaWaNotificationService.clearActiveCallState("test teardown")
        CalmaWaNotificationService.resetKeywordFallbackCountForTesting()
    }

    private fun configure(filterEnabled: Boolean, calmaWaEnabled: Boolean, allowed: Set<String> = emptySet()) =
        runBlocking {
            store.set(SettingsCatalog.NOTIFICATION_FILTER_ENABLED, filterEnabled)
            store.set(SettingsCatalog.CALMA_WA_ENABLED, calmaWaEnabled)
            store.set(SettingsCatalog.NOTIFICATION_ALLOWED_PACKAGES, allowed)
        }

    private fun chatNotification(pkg: String, key: String, sender: String): StatusBarNotification {
        val sbn = mockk<StatusBarNotification>()
        every { sbn.packageName } returns pkg
        every { sbn.key } returns key
        every { sbn.isOngoing } returns false
        every { sbn.notification } returns Notification.Builder(context, "messages_channel")
            .setContentTitle(sender)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .build()
        return sbn
    }

    private fun callNotification(pkg: String, key: String): StatusBarNotification {
        val hangUp = PendingIntent.getActivity(context, 305, Intent("HANG_UP"), PendingIntent.FLAG_IMMUTABLE)
        val sbn = mockk<StatusBarNotification>()
        every { sbn.packageName } returns pkg
        every { sbn.key } returns key
        every { sbn.isOngoing } returns true
        every { sbn.notification } returns Notification.Builder(context, "call_notification")
            .setCategory(Notification.CATEGORY_CALL)
            .setOngoing(true)
            .setExtras(android.os.Bundle().apply { putParcelable(Notification.EXTRA_HANG_UP_INTENT, hangUp) })
            .build()
        return sbn
    }

    @Test
    fun whatsAppChat_withFilterOnAndCalmaWaOn_keepsItsUnreadCountAndIsNotCancelled() {
        configure(filterEnabled = true, calmaWaEnabled = true)

        service.onNotificationPosted(chatNotification("com.whatsapp", "k1", "Alice"))

        assertThat(service.cancelledKeys).isEmpty()
        assertThat(CalmaWaNotificationService.unreadCounts.value).containsEntry("Alice", 1)
    }

    @Test
    fun whatsAppChat_unticked_inTheAllowList_stillGetsThroughWhileCalmaWaIsOn() {
        // A caregiver who unticked WhatsApp, or an import without it, must not break Calma WA.
        configure(filterEnabled = true, calmaWaEnabled = true, allowed = setOf("com.example.other"))

        service.onNotificationPosted(chatNotification("com.whatsapp.w4b", "k2", "Bob"))

        assertThat(service.cancelledKeys).isEmpty()
        assertThat(CalmaWaNotificationService.unreadCounts.value).containsEntry("Bob", 1)
    }

    @Test
    fun whatsAppChat_withCalmaWaOff_isCancelledAndTheCountIsUnchanged() {
        configure(filterEnabled = true, calmaWaEnabled = false)

        service.onNotificationPosted(chatNotification("com.whatsapp", "k3", "Alice"))

        assertThat(service.cancelledKeys).containsExactly("k3")
        assertThat(CalmaWaNotificationService.unreadCounts.value).isEmpty()
    }

    @Test
    fun whatsAppChat_withFilterOff_isNeverCancelled() {
        configure(filterEnabled = false, calmaWaEnabled = true)

        service.onNotificationPosted(chatNotification("com.whatsapp", "k4", "Alice"))

        assertThat(service.cancelledKeys).isEmpty()
        assertThat(CalmaWaNotificationService.unreadCounts.value).containsEntry("Alice", 1)
    }

    @Test
    fun otherApp_withFilterOn_isStillCancelled() {
        configure(filterEnabled = true, calmaWaEnabled = true)

        service.onNotificationPosted(chatNotification("com.example.shopping", "k5", "Offer"))

        assertThat(service.cancelledKeys).containsExactly("k5")
        assertThat(CalmaWaNotificationService.unreadCounts.value).isEmpty()
    }

    @Test
    fun whatsAppCall_withFilterOn_alwaysPasses_andIsTrackedWhileCalmaWaIsOn() {
        configure(filterEnabled = true, calmaWaEnabled = true)

        service.onNotificationPosted(callNotification("com.whatsapp", "call1"))

        assertThat(service.cancelledKeys).isEmpty()
        assertThat(CalmaWaNotificationService.hasActiveCall.value).isTrue()
    }

    @Test
    fun whatsAppCall_withFilterOnAndCalmaWaOff_isNotCancelled() {
        // Category "call" is always allowed, whichever app posted it.
        configure(filterEnabled = true, calmaWaEnabled = false)

        service.onNotificationPosted(callNotification("com.whatsapp", "call2"))

        assertThat(service.cancelledKeys).isEmpty()
    }
}
