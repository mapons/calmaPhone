package org.calmaphone.app.core.theme

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * D-03: the tokens encode product rules, so the rules are asserted rather than assumed.
 */
class TokensTest {

    /** The product tenet: anything the senior presses is 64dp or bigger. */
    @Test
    fun `senior touch targets meet the product minimum`() {
        assertThat(TouchTarget.comfortable.value).isAtLeast(64f)
        assertThat(TouchTarget.large.value).isAtLeast(TouchTarget.comfortable.value)
        assertThat(TouchTarget.hero.value).isAtLeast(TouchTarget.large.value)
    }

    /** Android's own floor, which even a caregiver-facing control may not go below. */
    @Test
    fun `the smallest target still clears the platform minimum`() {
        assertThat(TouchTarget.minimum.value).isAtLeast(48f)
    }

    /**
     * Every role a senior reads sits at or above the readable minimum. `status` is deliberately
     * excluded: it labels a glyph that already carries the meaning.
     */
    @Test
    fun `senior text roles are at least the readable minimum`() {
        val seniorRoles = listOf(
            TextSize.hero, TextSize.display, TextSize.title,
            TextSize.subtitle, TextSize.body, TextSize.label
        )

        seniorRoles.forEach { role ->
            assertThat(role.value).isAtLeast(TextSize.MINIMUM_SENIOR.value)
        }
    }

    @Test
    fun `the type scale descends without ties`() {
        val scale = listOf(
            TextSize.hero, TextSize.display, TextSize.title,
            TextSize.subtitle, TextSize.body, TextSize.label, TextSize.status
        ).map { it.value }

        assertThat(scale).isInStrictOrder(compareByDescending<Float> { it })
    }

    @Test
    fun `spacing and radius scales ascend`() {
        val spacing = listOf(Spacing.xs, Spacing.sm, Spacing.md, Spacing.lg, Spacing.xl, Spacing.xxl)
        assertThat(spacing.map { it.value }).isInOrder()

        val radius = listOf(Radius.sm, Radius.control, Radius.button, Radius.card, Radius.sheet, Radius.hero)
        assertThat(radius.map { it.value }).isInOrder()
    }
}
