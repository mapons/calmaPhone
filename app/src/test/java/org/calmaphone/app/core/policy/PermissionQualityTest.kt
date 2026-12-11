package org.calmaphone.app.core.policy

import android.Manifest
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Unit tests for [PermissionQuality].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PermissionQualityTest {

    private val selectedPhotosPermission = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        shadowOf(app).denyPermissions(*PermissionCatalog.coreRuntime(34).toTypedArray())
        shadowOf(app).denyPermissions(selectedPhotosPermission)
    }

    private fun testHistory(): PermissionQuality.GrantedHistory {
        val seen = mutableSetOf<String>()
        return PermissionQuality.GrantedHistory { current ->
            val prev = seen.toSet()
            seen.addAll(current)
            prev
        }
    }

    @Test
    fun standardPermissions_noWarnings() {
        shadowOf(app).grantPermissions(*PermissionCatalog.coreRuntime(34).toTypedArray())

        val report = PermissionQuality.check(app, sdkInt = 34)

        assertThat(report.hasWarnings).isFalse()
    }

    @Test
    fun partialPhotosAccess_detected() {
        shadowOf(app).grantPermissions(selectedPhotosPermission)

        val report = PermissionQuality.check(app, sdkInt = 34)

        assertThat(report.partialPhotos).isTrue()
        assertThat(report.hasWarnings).isTrue()
    }

    @Test
    fun oneTimePermissionRevoked_reportedAsRevoked() {
        val history = testHistory()
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        assertThat(PermissionQuality.check(app, sdkInt = 34, history = history).revoked).isEmpty()

        shadowOf(app).denyPermissions(Manifest.permission.CAMERA)
        val report = PermissionQuality.check(app, sdkInt = 34, history = history)

        assertThat(report.revoked).containsExactly(Manifest.permission.CAMERA)
        assertThat(report.hasWarnings).isTrue()
    }

    @Test
    fun neverGrantedPermission_notCountedAsRevoked() {
        val report = PermissionQuality.check(app, sdkInt = 34)

        assertThat(report.revoked).isEmpty()
        assertThat(report.hasWarnings).isFalse()
    }

    /**
     * X-12: the whole point. Revoking a runtime permission makes Android kill the app with
     * SIGKILL, so the in-memory record of what was granted starts empty in the next process and
     * `revoked` was permanently empty -- the mechanism meant to notice a permission disappearing
     * could never notice one. A durable history is supplied by the caller.
     */
    @Test
    fun revocationSurvivesAProcessRestart() {
        val persisted = mutableSetOf<String>()
        val history = PermissionQuality.GrantedHistory { current ->
            val previous = persisted.toSet()
            persisted.clear()
            persisted.addAll(current)
            previous
        }

        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        val first = PermissionQuality.check(app, history = history)
        assertThat(first.revoked).isEmpty()

        // The process dies here: only `persisted` survives.
        shadowOf(app).denyPermissions(Manifest.permission.CAMERA)

        val afterRestart = PermissionQuality.check(app, history = history)

        assertThat(afterRestart.revoked).contains(Manifest.permission.CAMERA)
        assertThat(afterRestart.hasWarnings).isTrue()
    }

    /** A permission this build stopped asking for is not a revocation to chase the caregiver about. */
    @Test
    fun aPermissionDroppedFromTheCatalogIsNotReportedAsRevoked() {
        val history = PermissionQuality.GrantedHistory { setOf("android.permission.SEND_SMS") }

        val report = PermissionQuality.check(app, history = history)

        assertThat(report.revoked).doesNotContain("android.permission.SEND_SMS")
    }
}
