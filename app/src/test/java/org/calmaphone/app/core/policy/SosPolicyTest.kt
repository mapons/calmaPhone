package org.calmaphone.app.core.policy

import org.calmaphone.app.core.data.EmergencyContact
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T-306: [SosPolicy] is the one rule the Home view model, the app drawer, the admin favourite
 * counter and the senior padlock share. These tests pin it, and pin that the slot count derived
 * from it agrees everywhere.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SosPolicyTest {

    private val maria = EmergencyContact(name = "Maria", relationship = "daughter", phoneNumber = "600123456")
    private val noNumber = EmergencyContact(name = "Pedro", relationship = "son", phoneNumber = "  ")
    private val juan = EmergencyContact(name = "Juan", relationship = "son", phoneNumber = "611000111")

    @Test
    fun `disabled switch hides SOS even with contacts`() {
        assertThat(SosPolicy.target(enabled = false, contacts = listOf(maria))).isNull()
    }

    @Test
    fun `no contacts means no SOS`() {
        assertThat(SosPolicy.target(enabled = true, contacts = emptyList())).isNull()
    }

    @Test
    fun `first contact without a number is skipped`() {
        assertThat(SosPolicy.target(enabled = true, contacts = listOf(noNumber, juan))).isEqualTo(juan)
    }

    @Test
    fun `only contacts without a number means no SOS`() {
        assertThat(SosPolicy.target(enabled = true, contacts = listOf(noNumber))).isNull()
    }

    @Test
    fun `enabled with contacts calls the first dialable one`() {
        assertThat(SosPolicy.target(enabled = true, contacts = listOf(maria, juan))).isEqualTo(maria)
    }

    @Test
    fun `json helper follows the same rule`() {
        val json = EmergencyContact.listToJson(listOf(noNumber, maria, juan))
        assertThat(SosPolicy.targetFromJson(enabled = true, contactsJson = json)).isEqualTo(maria)
        assertThat(SosPolicy.targetFromJson(enabled = false, contactsJson = json)).isNull()
        assertThat(SosPolicy.targetFromJson(enabled = true, contactsJson = "[]")).isNull()
        assertThat(SosPolicy.targetFromJson(enabled = true, contactsJson = "not json")).isNull()
    }

    /**
     * Home, drawer and admin build [HomeTiles.Flags] with `sos = target(...) != null`; with SOS off
     * the tile is absent from the ordered keys and the favourite quota grows by one slot.
     */
    @Test
    fun `switching SOS off frees its slot for the grid, the drawer and the admin quota`() {
        val json = EmergencyContact.listToJson(listOf(maria))

        fun flags(sosEnabled: Boolean) = HomeTiles.Flags(
            phone = true, calmaWa = true, sms = true, camera = true,
            gallery = false, contacts = false, identity = false, map = false,
            sos = SosPolicy.targetFromJson(sosEnabled, json) != null
        )

        val on = flags(true)
        val off = flags(false)

        assertThat(HomeTiles.orderedKeys(on, emptyList())).contains(HomeTiles.SOS)
        assertThat(HomeTiles.orderedKeys(off, emptyList())).doesNotContain(HomeTiles.SOS)
        assertThat(HomeTiles.favouriteCapacity(off, columns = 3, drawerEnabled = true))
            .isEqualTo(HomeTiles.favouriteCapacity(on, columns = 3, drawerEnabled = true) + 1)
    }
}
