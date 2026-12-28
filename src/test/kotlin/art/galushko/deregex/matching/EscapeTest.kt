package art.galushko.deregex.matching

import art.galushko.deregex.Deregex
import art.galushko.deregex.testsupport.ECMA_FULL
import art.galushko.deregex.testsupport.JdkComparison
import art.galushko.deregex.testsupport.PatternOracle
import art.galushko.deregex.testsupport.assertGenerates
import art.galushko.deregex.testsupport.assertSyntaxError
import art.galushko.deregex.testsupport.assertUnsupported
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource

/** Escapes for single characters, quotes, and character names. */
class EscapeTest {
    @Test
    fun javaEscapesForControlCharacters() {
        assertGenerates("\\n\\t\\r\\f", "\n\t\r\u000C")
        assertGenerates("\\a\\e", "\u0007\u001B")
    }

    @Test
    fun ecmaEscapesForControlCharacters() {
        assertGenerates("\\n\\t\\r\\f\\v\\0", "\n\t\r\u000C\u000B\u0000", options = ECMA_FULL)
        assertGenerates("\\0a", "\u0000a", options = ECMA_FULL)
        assertGenerates("[\\b]", "\u0008", options = ECMA_FULL)
    }

    @Test
    fun escapedPunctuationIsLiteral() {
        assertGenerates("\\.\\*\\[\\(\\\\\\-", ".*[(\\-")
        assertGenerates("\\.\\*\\[\\(\\\\\\-", ".*[(\\-", options = ECMA_FULL)
    }

    @Test
    fun ecmaTreatsUnknownEscapesAsLiterals() {
        assertGenerates("\\Q\\a\\e", "Qae", options = ECMA_FULL)
        assertGenerates("a\\h\\y", "ahy", options = ECMA_FULL)
    }

    @Test
    fun hexEscapes() {
        assertGenerates("\\x41\\x62", "Ab")
        assertGenerates("\\u0041\\u00E9", "A\u00E9")
        assertGenerates("\\x41\\u00E9", "A\u00E9", options = ECMA_FULL)
    }

    @ParameterizedTest
    @CsvSource("41,0041", "0000000041,0041", "000000000000000041,0041", "00000000,0000", "10FFFF,10FFFF", "00000010FFFF,10FFFF")
    fun bracedHexEscapesMayStartWithZeros(digits: String, codePoint: String) {
        val expected = Character.toString(codePoint.toInt(radix = 16))

        assertGenerates("\\x{$digits}", expected)
        assertGenerates("[\\x{$digits}]", expected)
        assertGenerates("\\u{$digits}", expected, options = ECMA_FULL)
        assertGenerates("[\\u{$digits}]", expected, options = ECMA_FULL)
    }

    @Test
    fun octalEscapesHaveUpToThreeDigits() {
        assertGenerates("\\0101", "A")
        assertGenerates("\\0377", "\u00FF")
        // The value may not exceed 0377, so the last digit is a literal.
        assertGenerates("\\0400", " 0")
        assertGenerates("\\018", "\u00018")
    }

    /** The JDK flips one bit of the character, whatever character it is. */
    @ParameterizedTest
    @MethodSource("javaControlEscapes")
    fun javaControlEscapeAcceptsAnyCharacter(pattern: String, expected: String) {
        assertGenerates(pattern, expected)
    }

    @Test
    fun ecmaControlEscapeAcceptsLettersOnly() {
        assertGenerates("\\cA\\ca[\\cZ]", "\u0001\u0001\u001A", options = ECMA_FULL)
        assertSyntaxError("\\c", 0, "Incomplete control escape \\c", ECMA_FULL)
        assertSyntaxError("\\c0", 0, "Invalid ECMA control escape \\c0", ECMA_FULL)
        assertSyntaxError("a\\c_", 1, "Invalid ECMA control escape \\c_", ECMA_FULL)
        assertSyntaxError("\\c\uD83D\uDE00", 0, "Invalid ECMA control escape \\c\uD83D\uDE00", ECMA_FULL)
        assertSyntaxError("\\c\uD83Da", 0, "Invalid ECMA control escape \\c\uD83D", ECMA_FULL)
    }

    @Test
    fun javaControlEscapeNeedsAWholeCharacter() {
        assertSyntaxError("a\\c", 1, "Incomplete control escape \\c")
        assertUnsupported("\\c\uD83Da", 2, "unpaired surrogate")
        assertUnsupported("\\c\uDC00", 2, "unpaired surrogate")
    }

    /** The JDK rewrites quotes before it parses, which changes the character that `\c` applies to. */
    @ParameterizedTest
    @MethodSource("quotesAfterControlEscapes")
    fun quoteDirectlyAfterAControlEscapeIsUnsupported(pattern: String, index: Int) {
        assertThat(JdkComparison.isValidForJdk(pattern)).isTrue()
        assertUnsupported(pattern, index, "quoted sequence \\Q directly after \\c control escape")
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "\\c\\Q", "\\c\\Qa\\E(", "\\c\\Qa\\E\\E", "[\\c\\Qa]", "\\c\\\\", "\\c\\\\Q", "\\c\\\\Qa", "\\c\\\\\\\\Q", "\\c\\\\\\\\Qa\\E",
            "(?x)\\c # comment\n\\\\Qa", "[\\c\\\\Qa\\E]", "\\c\\Q\\E\\\\Qa", "\\X\\c\\\\Qa", "\\c\\\\\\Q", "\\c\\\\\\\\\\Q",
            "\\c\\\\\\Q\\E", "\\c\\\\\\\\\\Q\\E", "\\c\\\\\\Q\\EQ", "\\c\\\\\\Qa\\E(", "\\c\\\\\\Qa\\E\\E",
            "[\\c\\\\\\Qa]", "[\\c\\\\\\Q\\E]", "\\c\\\\\\Q\\E\\E\\E",
        ],
    )
    fun controlEscapeCanMakeTheRestOfThePatternInvalid(pattern: String) {
        JdkComparison.assertBothReject(pattern)
    }

    @Test
    fun quotedCharactersAreLiterals() {
        assertGenerates("\\Q[a-z]+\\E", "[a-z]+")
        assertGenerates("x\\Qa.b", "xa.b")
        assertGenerates("\\Qa\\b\\E", "a\\b")
        assertGenerates("\\\\\\Qa*\\E", "\\a*")
    }

    /** The JDK removes an empty quote first, so a quantifier behind it repeats what stands before it. */
    @ParameterizedTest
    @MethodSource("emptyQuotes")
    fun emptyQuoteIsIgnored(pattern: String, expected: List<String>) {
        assertGenerates(pattern, *expected.toTypedArray())
    }

    @Test
    fun emptyQuoteBeforeAnOpenRepeat() {
        val plainPatterns = mapOf(
            "a\\Q\\E+" to "a+",
            "a\\Q\\E*" to "a*",
            "a\\Q\\E\\Q\\E+" to "a+",
            "(a)\\Q\\E+" to "a+",
            "a+\\Q\\E?" to "a+?",
            "a{2,\\Q\\E}" to "a{2,}",
        )
        for ((pattern, plain) in plainPatterns) {
            val values = Deregex.compile(pattern).withLength(0, 4).values().toList()

            assertThat(values).describedAs(pattern).isEqualTo(Deregex.compile(plain).withLength(0, 4).values().toList())
            values.forEach { value -> PatternOracle.assertMatches(pattern, value) }
        }
    }

    @Test
    fun emptyQuoteIsNothingToRepeat() {
        assertSyntaxError("\\Q\\E+", 4, "Dangling quantifier '+'")
        assertSyntaxError("a+\\Q\\E*", 6, "Stacked quantifier is not allowed")
        assertUnsupported("a+\\Q\\E+", 6, "possessive quantifier")
    }

    @ParameterizedTest
    @MethodSource("validNames")
    fun characterNameIsUnsupported(pattern: String, index: Int) {
        assertThat(JdkComparison.isValidForJdk(pattern)).isTrue()
        assertUnsupported(pattern, index, "named Unicode character escape \\N{...}")
    }

    @ParameterizedTest
    @MethodSource("unknownNames")
    fun unknownCharacterNameIsInvalid(pattern: String, index: Int) {
        assertThat(JdkComparison.isValidForJdk(pattern)).isFalse()
        assertSyntaxError(pattern, index, "Unknown or empty \\N{...} character name escape")
    }

    @Test
    fun characterNameNeedsBraces() {
        assertSyntaxError("[a-\\N]", 3, "Expected '{' after \\N")
        assertSyntaxError("\\N {SPACE}", 0, "Expected '{' after \\N")
        assertSyntaxError("\\N{LATIN SMALL LETTER Z", 0, "Unclosed \\N{...} character name escape")
        assertSyntaxError("[a-\\N{LATIN SMALL LETTER Z]", 3, "Unclosed \\N{...} character name escape")
    }

    @ParameterizedTest
    @CsvSource(
        "[\\x{1F601}-\\N{GRINNING FACE}],1",
        "[z-\\N{LATIN SMALL LETTER A}],1",
        "[\\N{LATIN SMALL LETTER Z}-a],1",
        "[\\N{GRINNING FACE}-z],1",
        "[\\N{LATIN SMALL LETTER Z}-\\N{LATIN SMALL LETTER A}],1",
        "[a&&\\N{LATIN SMALL LETTER Z}-a],4",
        "[b[\\N{LATIN SMALL LETTER Z}-a]],3",
        "(?x)[\\N{LATIN SMALL LETTER Z} - a],5",
        "\\X[\\N{LATIN SMALL LETTER Z}-a],3",
    )
    fun reversedRangeOfCharacterNamesIsInvalid(pattern: String, index: Int) {
        assertThat(JdkComparison.isValidForJdk(pattern)).isFalse()
        assertSyntaxError(pattern, index, "Reversed character range in character class")
    }

    /** Checks about 400 characters all over Unicode, so that the order of a range follows the code point behind each name. */
    @Test
    fun rangeOrderFollowsTheNamedCharacter() {
        val named = (0..Character.MAX_CODE_POINT)
            .filter { codePoint -> codePoint !in 0xD800..0xDFFF && Character.getName(codePoint) != null }
            .filterIndexed { i, _ -> i % 397 == 0 }
        val patterns = named.flatMap { codePoint ->
            val escape = "\\N{${Character.getName(codePoint)}}"
            listOf("[\\x{%x}-%s]".format(codePoint, escape), "[%s-\\x{%x}]".format(escape, maxOf(codePoint - 1, 0)))
        }

        assertThat(named).hasSizeGreaterThan(400)
        JdkComparison.assertSameValidity(patterns)
    }

    /** The JDK escapes some quoted characters before it reads a name, which makes the name unknown. */
    @Test
    fun quotedAsciiInACharacterNameIsValidWhereTheJdkAcceptsIt() {
        val letters = (('A'..'Z') + ('a'..'z')).map { letter -> "\\N{LATIN SMALL LETTER \\Q$letter\\E}" }
        val firstDigits = ('0'..'9').map { digit -> "\\N{PRIVATE USE AREA E\\Q$digit\\E00}" }
        val laterDigits = listOf("E012", "E345", "E678", "E900").map { hex -> "\\N{PRIVATE USE AREA \\Q$hex\\E}" }
        val everyCharacter = (0x00..0x7F).map { code -> code.toChar() }.flatMap { ch ->
            listOf(
                "\\N{${ch}SPACE}",
                "\\N{SPACE$ch}",
                "\\N{\\Q$ch\\ESPACE}",
                "\\N{SPACE\\Q$ch\\E}",
                "\\N{\\QSPACE$ch\\E}",
                "\\N{\\Q\\E${ch}SPACE}",
                "(?x)\\N{\\Q$ch\\ESPACE}",
                "(?x)[\\N{SPACE\\Q$ch\\E}]",
            )
        }

        JdkComparison.assertSameValidity(letters + firstDigits + laterDigits + everyCharacter)
    }

    companion object {
        @JvmStatic
        fun javaControlEscapes(): List<Arguments> = listOf(
            arguments("\\c@", "\u0000"),
            arguments("\\cA", "\u0001"),
            arguments("\\cZ", "\u001A"),
            arguments("\\ca", "!"),
            arguments("\\c_", "\u001F"),
            arguments("\\c?", "\u007F"),
            arguments("\\c ", "`"),
            arguments("\\c a", "`a"),
            arguments("\\c\u00E9", "\u00A9"),
            arguments("[\\c\u00E9]", "\u00A9"),
            arguments("\\c\u0080", "\u00C0"),
            arguments("\\c\u0100", "\u0140"),
            arguments("\\c\uD83D\uDE00", "\uD83D\uDE40"),
            arguments("\\c\\", "\u001C"),
            arguments("[\\c\\]", "\u001C"),
            arguments("\\c\\\\a", "\u001C\u0007"),
            arguments("\\c\\\\\\\\a", "\u001C\\\u0007"),
            arguments("\\c\\\\\\\\\\\\a", "\u001C\\\\\u0007"),
            arguments("\\c\\\\\\E", "\u001C\\E"),
            arguments("\\cA\\Qa\\E", "\u0001a"),
            arguments("\\c[\\Qa\\E", "\u001Ba"),
            arguments("\\c\\Q\\Ea", "!"),
        )

        @JvmStatic
        fun quotesAfterControlEscapes(): List<Arguments> = listOf(
            arguments("\\c\\Qa", 0),
            arguments("(?x)\\c \\Qa", 4),
            arguments("(?x)\\c # comment\n\\Qa", 4),
            arguments("\\c\\Qa\\E", 0),
            arguments("\\c\\Qa\\Eb*", 0),
            arguments("[\\c\\Qa\\E]", 1),
            arguments("\\c\\Q\\E\\Qa", 0),
            arguments("\\c\\\\\\Qa", 0),
            arguments("\\c\\\\\\\\\\Qa", 0),
            arguments("\\c\\\\\\Qa\\E", 0),
            arguments("x\\c\\\\\\Q.\\Ey", 1),
            arguments("(?x)\\c # comment\n\\\\\\Qa", 4),
            arguments("\\c\\\\\\Q\\Ea", 0),
            arguments("\\c\\\\\\\\\\Q\\Ea", 0),
            arguments("\\c\\\\\\Q\\E\\Qa", 0),
            arguments("\\c\\\\\\Qa\\Eb*", 0),
            arguments("\\c\\\\\\Qa(", 0),
            arguments("[\\c\\\\\\Qa\\E]", 1),
            arguments("[\\c\\\\\\Q\\E]]", 1),
            arguments("\\c\\\\\\Q\\E\\E", 0),
            arguments("(?x)\\c\\\\\\Q\\E a", 4),
            arguments("\\c\\Q\\E\\\\\\Qa", 0),
        )

        @JvmStatic
        fun emptyQuotes(): List<Arguments> = listOf(
            arguments("a\\Q\\E?", listOf("", "a")),
            arguments("a\\Q\\E{2}", listOf("aa")),
            arguments("a{\\Q\\E2}", listOf("aa")),
            arguments("a{2\\Q\\E}", listOf("aa")),
            arguments("a{1\\Q\\E2}", listOf("a".repeat(12))),
            arguments("a{2,\\Q\\E3}", listOf("aa", "aaa")),
            arguments("a{2\\Q\\E,3}", listOf("aa", "aaa")),
            arguments("a{\\Q\\E2\\Q\\E,\\Q\\E3\\Q\\E}", listOf("aa", "aaa")),
            arguments("\\x\\Q\\E41", listOf("A")),
            arguments("(?\\Q\\Ei)a", listOf("a", "A")),
            arguments("a(?\\Q\\E<=a)b", listOf("ab")),
            arguments("a(?\\Q\\E<!b)b", listOf("ab")),
        )

        @JvmStatic
        fun validNames(): List<Arguments> = listOf(
            arguments("\\N{LATIN SMALL LETTER Z}", 0),
            arguments("\\N{latin small letter z}", 0),
            arguments("\\N{ LATIN SMALL LETTER Z }", 0),
            arguments("\\N{GRINNING FACE}", 0),
            arguments("\\N{HIGH SURROGATES D800}", 0),
            arguments("[\\N{LATIN SMALL LETTER Z}]", 1),
            arguments("[a-\\N{LATIN SMALL LETTER Z}]", 3),
            arguments("[z-\\N{LATIN SMALL LETTER Z}]", 3),
            arguments("[a-\\N{GRINNING FACE}]", 3),
            arguments("[\\x{1F600}-\\N{GRINNING FACE}]", 11),
            arguments("[\\N{LATIN SMALL LETTER A}-z]", 1),
            arguments("[\\N{GRINNING FACE}-\\x{1F64F}]", 1),
            arguments("[\\N{GRINNING FACE}-]", 1),
            arguments("[\\N{LATIN SMALL LETTER A}-\\N{LATIN SMALL LETTER Z}]", 1),
            arguments("(?<=[a-\\N{LATIN SMALL LETTER Z}])", 7),
            arguments("(?x)[ a - \\N{LATIN SMALL LETTER Z} ]", 10),
            arguments("(?x)\\N #c\n{SPACE}", 4),
            // The JDK leaves quoted letters alone, and quoted digits that do not come first.
            arguments("\\N{\\QSPACE\\E}", 0),
            arguments("\\N{ \\QSPACE\\E }", 0),
            arguments("\\N{LINE FEED (\\QLF\\E)}", 0),
            arguments("\\N{HIGH SURROGATES \\Qd800\\E}", 0),
            arguments("\\N{VARIATION SELECTOR-\\Q\\E1}", 0),
            arguments("[a-\\N{VARIATION SELECTOR-\\Q\\E1}]", 3),
            arguments("(?x)\\N{VARIATION SELECTOR-\\Q\\E1}", 4),
            arguments("(?x)[a-\\N{VARIATION SELECTOR-\\Q\\E1}]", 7),
            arguments("\\N{CJK UNIFIED IDEOGRAPHS EXTENSION B 2\\QA6D6\\E}", 0),
            arguments("[a-\\N{CJK UNIFIED IDEOGRAPHS EXTENSION B 2\\QA6D6\\E}]", 3),
            arguments("\\N{CJK UNIFIED IDEOGRAPHS EXTENSION B 2\\QA6\\E\\QD6\\E}", 0),
            arguments("(?x)\\N{CJK UNIFIED IDEOGRAPHS EXTENSION B 2\\QA6D6\\E}", 4),
        )

        @JvmStatic
        fun unknownNames(): List<Arguments> = listOf(
            arguments("\\N{NO SUCH NAME}", 0),
            arguments("[\\N{NO SUCH NAME}]", 1),
            arguments("[a-\\N{NO SUCH NAME}]", 3),
            arguments("[\\N{NO SUCH NAME}-z]", 1),
            arguments("\\N{}", 0),
            arguments("[a-\\N{}]", 3),
            arguments("\\N{ }", 0),
            arguments("(?x)\\N{LATINSMALLLETTERZ}", 4),
            // The JDK turns a quoted space, sign, or first digit into an escape, which no name contains.
            arguments("\\N{LATIN\\Q \\ESMALL LETTER Z}", 0),
            arguments("\\N{LATIN SMALL LETTER A\\Q \\E}", 0),
            arguments("\\N{LINE FEED \\Q(\\ELF)}", 0),
            arguments("\\N{SPACE\\Q}", 0),
            arguments("\\N{SPACE\\Q\u00E9\\E}", 0),
            arguments("\\N{VARIATION SELECTOR-\\Q1\\E}", 0),
            arguments("[a-\\N{VARIATION SELECTOR-\\Q1\\E}]", 3),
            arguments("(?x)\\N{VARIATION SELECTOR-\\Q1\\E}", 4),
            arguments("(?x)[a-\\N{VARIATION SELECTOR-\\Q1\\E}]", 7),
            arguments("\\N{VARIATION SELECTOR-\\Q10\\E}", 0),
            arguments("\\N{VARIATION SELECTOR-1\\Q0\\E}", 0),
            arguments("\\N{VARIATION SELECTOR-\\Q9\\E}", 0),
            arguments("\\N{VARIATION SELECTOR-\\Q\\E\\Q1\\E}", 0),
            arguments("\\N{VARIATION SELECTOR\\Q-1\\E}", 0),
            arguments("\\N{CJK UNIFIED IDEOGRAPHS EXTENSION B 2A\\Q6D6\\E}", 0),
            arguments("(?x)[a-\\N{CJK UNIFIED IDEOGRAPHS EXTENSION B 2A\\Q6D6\\E}]", 7),
            arguments("\\N{CJK UNIFIED IDEOGRAPHS EXTENSION B \\Q2A6D6\\E}", 0),
            arguments("\\N{CJK UNIFIED IDEOGRAPHS EXTENSION B 2\\QA\\E\\Q6D6\\E}", 0),
        )
    }
}
