package org.calmaphone.app.features.notifications

import org.calmaphone.app.CalmaLauncherApp
import org.calmaphone.app.IncomingMessageAlert
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * N-01/N-08: an arriving SMS must still be announced when nothing was on screen at the time.
 *
 * The alert used to travel on a replay-less SharedFlow with one buffered slot, emitted with
 * tryEmit. With no active collector -- the phone in a pocket, the Activity stopped -- the alert
 * was dropped and the senior was never told. It is state now, held until a screen consumes it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IncomingMessageAlertTest {

    private val app: CalmaLauncherApp = ApplicationProvider.getApplicationContext()

    private fun alert(body: String) = IncomingMessageAlert(
        senderName = "Hija",
        senderNumber = "+34600111222",
        messageBody = body
    )

    @Test
    fun anAlertRaisedWithNobodyWatchingIsStillPendingLater() {
        app.consumeIncomingMessage()

        app.triggerIncomingMessageAlert(alert("Voy para allá"))

        // Nothing was collecting when it was raised; it must still be there for the next screen.
        assertThat(app.pendingIncomingMessage.value?.messageBody).isEqualTo("Voy para allá")
    }

    @Test
    fun consumingClearsIt() {
        app.triggerIncomingMessageAlert(alert("Hola"))
        assertThat(app.pendingIncomingMessage.value).isNotNull()

        app.consumeIncomingMessage()

        assertThat(app.pendingIncomingMessage.value).isNull()
    }

    @Test
    fun aSecondMessageReplacesTheOneStillPending() {
        app.triggerIncomingMessageAlert(alert("Primero"))
        app.triggerIncomingMessageAlert(alert("Segundo"))

        // One dialog at a time: the newest message is the one shown, and the Home feed keeps the
        // running count of everything unread.
        assertThat(app.pendingIncomingMessage.value?.messageBody).isEqualTo("Segundo")
    }
}
