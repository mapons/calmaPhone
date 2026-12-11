package org.calmaphone.app.core.system

import android.view.KeyEvent
import org.calmaphone.app.core.audio.VolumeLockManager

/**
 * Intercepts hardware keys such as volume up/down to preserve volume lock constraints
 * and prevent unauthorized volume adjustments.
 */
class HardwareKeyInterceptor(
    /**
     * S-15: during a call the volume keys belong to the call. Consumed like the rest of the time,
     * a senior who could not hear pressed volume up and nothing happened, and the call screen has
     * no volume control of its own.
     */
    private val isCallInProgress: () -> Boolean = { false },
    private val volumeLockManagerProvider: () -> VolumeLockManager?
) {
    /**
     * Intercepts hardware key events.
     * @return true if the event was consumed and should not be propagated further.
     */
    fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val volumeLockManager = volumeLockManagerProvider() ?: return false
        if (isCallInProgress()) return false
        if (volumeLockManager.isLockActive && !volumeLockManager.isTemporarySilenceActive()) {
            if (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || event.keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    volumeLockManager.enforceVolume()
                }
                return true // Consume to prevent system DND/volume panel popup
            }
        }
        return false
    }
}
