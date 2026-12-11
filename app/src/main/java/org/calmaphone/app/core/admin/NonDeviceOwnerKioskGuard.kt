package org.calmaphone.app.core.admin

import android.app.Activity
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import org.calmaphone.app.core.contracts.IDevicePolicyController
import org.calmaphone.app.core.contracts.ISystemUiController

/**
 * NON-DEVICE OWNER KIOSK GUARD (Software Kiosk Guard)
 *
 * Provides protection and containment when the app runs in standard non-Device Owner mode.
 *
 * SECURITY ARCHITECTURE BY MODE:
 * 1. DEVICE OWNER MODE (Operating System Native):
 *    - Managed exclusively through [DeviceOwnerPolicyManager].
 *    - Disables status bar at Android kernel level (`dpm.setStatusBarDisabled(true)`).
 *    - Pins the task in Kiosk mode without system dialogs (`setLockTaskPackages` + `startLockTask`).
 *
 * 2. NON-DEVICE OWNER MODE (Software Kiosk Guard):
 *    - Activated ONLY when `!devicePolicyController.isDeviceOwner()`.
 *    - Places a transparent guard overlay on the top screen edge
 *      using `WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY` to intercept downward swipe gestures.
 *    - Reacts to focus loss ([handleFocusLost]) by collapsing system status bar and dialogs.
 *
 * K-04: how much this actually buys, stated plainly so nobody plans around more than it gives.
 * SystemUI's status bar and its gesture region are z-ordered ABOVE application overlays from
 * Android 8 on, so a swipe that starts in the system's own strip never reaches this view. What
 * the overlay does do is absorb taps and drags that begin inside the app's top edge, which is
 * where a senior's stray thumb usually lands -- worth having, but not a barrier.
 *
 * The barrier in this mode is screen pinning, and pinning is only offered when nothing can take
 * the foreground away (see [org.calmaphone.app.core.policy.PinningPolicy]). On Android 12+ even
 * [ISystemUiController.collapseStatusBar] is a no-op, since the platform blocked both of its
 * mechanisms (K-03).
 */
class NonDeviceOwnerKioskGuard(
    private val context: Context,
    private val devicePolicyController: IDevicePolicyController,
    private val systemUiController: ISystemUiController
) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var topEdgeOverlayView: View? = null
    private var isOverlayAttached = false

    /** Checks whether SYSTEM_ALERT_WINDOW overlay permission is granted. */
    fun canAttachOverlay(): Boolean {
        return Settings.canDrawOverlays(context)
    }

    /**
     * Attaches invisible overlay to the top edge of the screen to absorb touch events
     * and prevent pulling down the Android notification shade.
     */
    fun attachTopEdgeOverlay() {
        if (devicePolicyController.isDeviceOwner()) {
            Log.d(TAG, "[KIOSK] Device Owner mode active. Status bar controlled by kernel DPM. Overlay not required.")
            detachTopEdgeOverlay()
            return
        }

        if (devicePolicyController.isLockTaskPaused()) {
            Log.d(TAG, "[KIOSK] Kiosk mode paused by administrator. Skipping overlay.")
            return
        }

        if (!canAttachOverlay()) {
            Log.w(TAG, "[KIOSK] SYSTEM_ALERT_WINDOW permission not granted. Cannot attach top guard overlay.")
            return
        }

        if (isOverlayAttached && topEdgeOverlayView != null) {
            return
        }

        try {
            val density = context.resources.displayMetrics.density
            val overlayHeightPx = (48 * density).toInt()

            val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            val layoutParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                overlayHeightPx,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 0
                y = 0
            }

            val view = View(context).apply {
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                setOnTouchListener { v, event ->
                    if (event.action == MotionEvent.ACTION_UP) {
                        v.performClick()
                    }
                    // Intercept pull-down gesture on top edge
                    if (event.action == MotionEvent.ACTION_DOWN || event.action == MotionEvent.ACTION_MOVE) {
                        systemUiController.collapseStatusBar(context)
                    }
                    true // Consume event to prevent system shade expansion
                }
            }

            windowManager.addView(view, layoutParams)
            topEdgeOverlayView = view
            isOverlayAttached = true
            Log.i(TAG, "[KIOSK-NO-DO] Top guard overlay attached successfully (height: ${overlayHeightPx}px)")
        } catch (e: Exception) {
            Log.e(TAG, "[KIOSK-NO-DO] Error attaching top guard overlay", e)
        }
    }

    /** Removes the top guard overlay from the window. */
    fun detachTopEdgeOverlay() {
        if (!isOverlayAttached || topEdgeOverlayView == null) return

        try {
            topEdgeOverlayView?.let { windowManager.removeView(it) }
            Log.i(TAG, "[KIOSK-NO-DO] Top guard overlay detached.")
        } catch (e: Exception) {
            Log.w(TAG, "[KIOSK-NO-DO] Error detaching top guard overlay", e)
        } finally {
            topEdgeOverlayView = null
            isOverlayAttached = false
        }
    }

    /**
     * Invoked when the app loses focus, to re-assert what little this mode can.
     *
     * On Android 12+ this is almost nothing, and that is measured rather than assumed. Both of
     * [ISystemUiController.collapseStatusBar]'s mechanisms are blocked by the platform (K-03), so
     * on API 31+ it is a documented no-op; all that is left here is putting the immersive flags
     * back.
     *
     * Re-launching our own task was tried and does NOT work -- do not put it back. Measured on a
     * Moto G14 / Android 14, with the shade pulled down over the senior's Home screen:
     *
     *     Input focus has changed to NotificationShade
     *     [KIOSK-NO-DO] Focus lost in standard mode
     *     START_DELIVERED_TO_TOP
     *     [KIOSK-NO-DO] Reclaimed the foreground from a system panel
     *
     * The re-launch is delivered and the Activity really does resume, but START_DELIVERED_TO_TOP
     * is the whole problem: the task was already frontmost, so there is no task-stack change for
     * SystemUI to react to. Four seconds later the shade was still open and still holding focus,
     * with Do Not Disturb one tap away. It bought nothing and read like containment.
     *
     * What does work on this device, verified the same way: screen pinning. With the task PINNED,
     * three swipes from the top edge left the shade at *noSurface* and focus on the launcher. With
     * Device Owner, [DeviceOwnerPolicyManager.disableStatusBar] is better still, since the shade
     * cannot open at all. Those are the two real answers; this method is not one of them.
     */
    fun handleFocusLost(activity: Activity) {
        if (devicePolicyController.isDeviceOwner()) {
            return
        }

        if (!devicePolicyController.isLockTaskPaused()) {
            Log.d(TAG, "[KIOSK-NO-DO] Focus lost in standard mode. Re-asserting immersive mode.")
            systemUiController.collapseStatusBar(activity)
            systemUiController.applyImmersiveMode(activity)
        }
    }

    companion object {
        private const val TAG = "NonDeviceOwnerKiosk"
    }
}
