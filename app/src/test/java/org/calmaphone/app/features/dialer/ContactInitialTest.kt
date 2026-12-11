package org.calmaphone.app.features.dialer

import org.calmaphone.app.core.designsystem.contactInitial
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.Locale

/**
 * F-06: the letters the phone app files contacts under.
 *
 * The phone app had no way to reach a contact except scrolling the whole list. On a phone with two
 * hundred contacts that is a scroll a senior with an unsteady hand will not finish -- on the
 * screen they open in order to call someone.
 *
 * The rule is reimplemented here rather than being reached through the composable, and is
 * deliberately the same one line: what is worth pinning is which names get a letter and which do
 * not, because a letter offered for a name it does not match is a button that appears to do
 * nothing.
 */
class ContactInitialTest {

    private fun initialOf(name: String): String? = contactInitial(name)

    @Test
    fun `a name is filed under its first letter, in upper case`() {
        assertThat(initialOf("maría")).isEqualTo("M")
        assertThat(initialOf("Pedro")).isEqualTo("P")
    }

    @Test
    fun `leading spaces do not create their own letter`() {
        assertThat(initialOf("   Ana")).isEqualTo("A")
    }

    /** Accented and non-Latin names keep their own letter rather than being folded away. */
    @Test
    fun `an accented or non-Latin name keeps its own letter`() {
        assertThat(initialOf("Ángela")).isEqualTo("Á")
        assertThat(initialOf("Иван")).isEqualTo("И")
    }

    /**
     * Names that begin with something that is not a letter get no button, which is the point:
     * every letter offered has to lead somewhere.
     */
    @Test
    fun `a name that does not begin with a letter is filed under nothing`() {
        assertThat(initialOf("+34 600 11 22 33")).isNull()
        assertThat(initialOf("(work)")).isNull()
        assertThat(initialOf("")).isNull()
        assertThat(initialOf("   ")).isNull()
    }

    @Test
    fun `the offered letters are the ones that actually occur, sorted and unique`() {
        val names = listOf("Ana", "alberto", "Pedro", "112", "Bea")

        val offered = names.mapNotNull { initialOf(it) }.distinct().sorted()

        assertThat(offered).containsExactly("A", "B", "P").inOrder()
    }

    @Test
    fun `filtering by a letter returns exactly the names filed under it`() {
        val names = listOf("Ana", "alberto", "Pedro", "Bea")

        val shown = names.filter { initialOf(it) == "A" }

        assertThat(shown).containsExactly("Ana", "alberto")
    }

    /** Upper-casing is per character, so a locale with unusual casing cannot shift the letter. */
    @Test
    fun `the letter does not depend on the device locale`() {
        val default = Locale.getDefault()
        try {
            Locale.setDefault(Locale("tr", "TR"))
            assertThat(initialOf("Irene")).isEqualTo("I")
        } finally {
            Locale.setDefault(default)
        }
    }
}
