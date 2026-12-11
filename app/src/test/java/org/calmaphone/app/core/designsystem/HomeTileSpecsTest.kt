package org.calmaphone.app.core.designsystem

import org.calmaphone.app.core.policy.HomeTiles
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * L-05: one table decides what a built-in tile looks like, and every tile is distinguishable.
 *
 * The Home grid and the app drawer each had their own. WhatsApp and Messages shared a generic chat
 * bubble on Home, in two greens a few shades apart -- two tiles the senior has to tell apart at a
 * glance, drawn almost identically -- while the drawer gave WhatsApp a microphone and Messages a
 * blue envelope. A tile that overflowed off the grid changed appearance on the way.
 */
class HomeTileSpecsTest {

    @Test
    fun `every built-in tile key has a spec`() {
        val keys = listOf(
            HomeTiles.PHONE, HomeTiles.CALMA_WA, HomeTiles.SMS, HomeTiles.CAMERA,
            HomeTiles.GALLERY, HomeTiles.CONTACTS, HomeTiles.IDENTITY, HomeTiles.MAP,
            HomeTiles.APPS_DRAWER, HomeTiles.SOS
        )

        val missing = keys.filter { HomeTileSpecs.of(it) == null }

        assertThat(missing).isEmpty()
    }

    @Test
    fun `an installed app's tile key has no built-in spec`() {
        assertThat(HomeTileSpecs.of(HomeTiles.appKey("com.example.app"))).isNull()
    }

    /** Two tiles drawn with the same glyph are two tiles the user cannot tell apart. */
    @Test
    fun `no two tiles share an icon`() {
        val icons = HomeTileSpecs.ALL.map { it.icon.name }

        assertThat(icons).containsNoDuplicates()
    }

    @Test
    fun `no two tiles share an accent colour`() {
        val accents = HomeTileSpecs.ALL.map { it.accent.value }

        assertThat(accents).containsNoDuplicates()
    }

    /**
     * The specific pair the finding was about. Colour alone fails a colour-blind user and shape
     * alone fails at a glance, so the two messaging tiles must differ in both.
     */
    @Test
    fun `whatsapp and messages differ in both shape and colour`() {
        val whatsapp = HomeTileSpecs.of(HomeTiles.CALMA_WA)!!
        val messages = HomeTileSpecs.of(HomeTiles.SMS)!!

        assertThat(whatsapp.icon.name).isNotEqualTo(messages.icon.name)
        assertThat(whatsapp.accent).isNotEqualTo(messages.accent)
    }

    @Test
    fun `every spec reports the key it is filed under`() {
        HomeTileSpecs.ALL.forEach { spec ->
            assertThat(HomeTileSpecs.of(spec.key)).isEqualTo(spec)
        }
    }
}
