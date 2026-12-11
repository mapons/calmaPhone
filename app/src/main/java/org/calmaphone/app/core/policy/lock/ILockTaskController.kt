package org.calmaphone.app.core.policy.lock

import android.app.Activity

/**
 * Screen lock task containment controller.
 *
 * Implements two containment mechanisms through a shared contract:
 * - [DeviceOwnerLockTask]: package allowlist and silent background containment.
 * - [ScreenPinningLockTask]: standard Android screen pinning with system confirmation dialog.
 */
interface ILockTaskController {

    /** Confines the app in lock task mode. Returns false if impossible (unsupported, OOBE active, paused). */
    fun start(activity: Activity, allowedPackages: List<String> = emptyList()): Boolean

    /** Releases lock task containment without marking as temporary pause. */
    fun stop(activity: Activity)

    /** Escape hatch: releases containment to open external system activity. */
    fun pause(activity: Activity)

    /** Resumes containment and re-locks task. */
    fun resume(activity: Activity)

    val isPaused: Boolean
}
