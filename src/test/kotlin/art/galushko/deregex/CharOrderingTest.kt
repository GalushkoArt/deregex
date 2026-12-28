package art.galushko.deregex

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

/** The order of characters, seen through a pattern that matches each of them. */
class CharOrderingTest {
    @Test
    fun orderingDecidesTheOrderOfValues() {
        val readable = ('a'..'z') + ('A'..'Z') + ('0'..'9')

        assertThat(charactersOf("[A-Za-z0-9]", CharOrdering.READABLE)).isEqualTo(readable.map(Char::code))
        assertThat(charactersOf("[A-Za-z0-9]", CharOrdering.CODE_POINT)).isEqualTo(readable.sorted().map(Char::code))
    }

    /** Characters above U+FFFF come last in both orderings, because their strings have two UTF-16 units. */
    @ParameterizedTest(name = "{0}")
    @EnumSource(CharOrdering::class)
    fun everyCharacterHasOnePlace(ordering: CharOrdering) {
        val inOrder = (0..0xD7FF) + (0xE000..0x10FFFF)
        val generated = charactersOf(ANY_CHARACTER, ordering)

        assertThat(generated == inOrder).isEqualTo(ordering == CharOrdering.CODE_POINT)
        assertThat(generated.sorted() == inOrder).describedAs("every character once").isTrue()
        assertThat(generated.takeLast(0x100000) == (0x10000..0x10FFFF).toList()).describedAs("supplementary characters last").isTrue()
    }

    /** This order must never change, or the same pattern would give other values after an update. */
    @Test
    fun readableOrderPutsCommonCharactersFirst() {
        val expected = listOf(
            'a'..'z', 'A'..'Z', '0'..'9',
            '!'..'/', ':'..'@', '['..'`', '{'..'~', ' '..' ',
            // Latin-1 letters, lower case first, then its punctuation.
            '\u00E0'..'\u00F6', '\u00F8'..'\u00FF', '\u00DF'..'\u00DF', '\u00C0'..'\u00D6', '\u00D8'..'\u00DE',
            '\u00A1'..'\u00BF', '\u00D7'..'\u00D7', '\u00F7'..'\u00F7',
            '\u0100'..'\u2027', '\u202A'..'\uD7FF', '\uE000'..'\uFFFF',
            // White space: line feed, carriage return, tab, form feed, vertical tab, and the Unicode ones.
            '\n'..'\n', '\r'..'\r', '\t'..'\t', '\u000C'..'\u000C', '\u000B'..'\u000B',
            '\u00A0'..'\u00A0', '\u2028'..'\u2029', '\u0085'..'\u0085',
            '\u0000'..'\u0008', '\u000E'..'\u001F', '\u007F'..'\u0084', '\u0086'..'\u009F',
        ).flatten().map(Char::code)

        assertThat(charactersOf(ANY_CHARACTER, CharOrdering.READABLE, maxLength = 1)).isEqualTo(expected)
    }

    @Test
    fun orderingAppliesToEveryPosition() {
        val values = { ordering: CharOrdering ->
            Deregex.compile("[aB]{2}", RegexOptions.builder().charOrdering(ordering).build()).values().toList()
        }

        assertThat(values(CharOrdering.READABLE)).containsExactly("aa", "aB", "Ba", "BB")
        assertThat(values(CharOrdering.CODE_POINT)).containsExactly("BB", "Ba", "aB", "aa")
    }

    private fun charactersOf(pattern: String, ordering: CharOrdering, maxLength: Int = 2): List<Int> =
        Deregex.compile(pattern, RegexOptions.builder().charOrdering(ordering).build())
            .withLength(1, maxLength).values().map { value -> value.codePointAt(0) }.toList()

    private companion object {
        const val ANY_CHARACTER: String = "[\\x00-\\x{10FFFF}]"
    }
}
