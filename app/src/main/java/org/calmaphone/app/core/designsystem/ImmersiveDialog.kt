package org.calmaphone.app.core.designsystem

import android.view.View
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Keeps Android's status and navigation bars hidden while a dialog is showing.
 *
 * A Compose `Dialog` (and every `AlertDialog`) is a window of its own, and it does not inherit the
 * Activity's immersive mode: the moment one opened, the system navigation bar came back underneath
 * it, handing the senior Back/Home/Recents buttons the launcher otherwise keeps out of reach.
 *
 * Call it anywhere inside the dialog's content (for an `AlertDialog`, inside `title` or `text`).
 * Outside a dialog it does nothing.
 */
@Composable
fun HideSystemBarsInDialog() {
    val view = LocalView.current
    SideEffect {
        val window = view.dialogWindow() ?: return@SideEffect
        try {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } catch (e: Exception) {
            // A window that is being torn down; nothing to hide.
            android.util.Log.d("ImmersiveDialog", "Failed to hide system bars in dialog (window may be detaching)", e)
        }
    }
}

/** The dialog window [this] view lives in, found through Compose's DialogWindowProvider. */
private fun View.dialogWindow(): Window? {
    var current: Any? = this
    while (current != null) {
        if (current is DialogWindowProvider) return current.window
        current = (current as? View)?.parent
    }
    return null
}
