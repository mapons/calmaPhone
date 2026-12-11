package org.calmaphone.app.core.telephony

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Tests for the number matching that decides whether the phone rings (C-31).
 *
 * CallFilterEvaluatorTest replaces ContactsRepository with a fake whose lookup is an exact map hit,
 * so under CONTACTS_ONLY / FAVORITES_ONLY it proves the policy and not the matching -- and the
 * matching is the half that fails in the field, when a contact is stored with a country code and
 * the incoming call is not.
 */
class PhoneNumberMatcherTest {

    @Test
    fun `the same number in the formats people actually store produces one key`() {
        val expected = PhoneNumberMatcher.normalize("600333444")
        for (variant in listOf(
            "600333444",
            "600 333 444",
            "+34600333444",
            "+34 600 333 444",
            "0034600333444",
            "600-333-444"
        )) {
            assertThat(PhoneNumberMatcher.normalize(variant)).isEqualTo(expected)
        }
    }

    @Test
    fun `different numbers do not collide`() {
        assertThat(PhoneNumberMatcher.normalize("600333444"))
            .isNotEqualTo(PhoneNumberMatcher.normalize("910999888"))
    }

    @Test
    fun `short codes and digit-free senders are not indexable`() {
        // A digit-free SMS sender used to normalise to the empty string and land on whatever
        // contact had been indexed under it.
        assertThat(PhoneNumberMatcher.indexKey("")).isNull()
        assertThat(PhoneNumberMatcher.indexKey("BBVA")).isNull()
        assertThat(PhoneNumberMatcher.indexKey("22333")).isNull()
    }

    @Test
    fun `a full national number is indexable`() {
        assertThat(PhoneNumberMatcher.indexKey("+34 612 345 678")).isEqualTo("612345678")
    }

    @Test
    fun `the key is only a candidate - it cannot tell these two apart`() {
        // Documents the honest limit of trailing-digit matching, and why ContactsRepository
        // confirms every hit with PhoneNumberUtils.compare instead of trusting the index.
        assertThat(PhoneNumberMatcher.normalize("+34612345678"))
            .isEqualTo(PhoneNumberMatcher.normalize("+1612345678"))
    }
}
