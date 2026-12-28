package art.galushko.deregex.matching

import art.galushko.deregex.CharUniverse
import art.galushko.deregex.Deregex
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.testsupport.BOTH_DIALECTS
import art.galushko.deregex.testsupport.ECMA_FULL
import art.galushko.deregex.testsupport.JdkComparison
import art.galushko.deregex.testsupport.assertGenerates
import art.galushko.deregex.testsupport.assertGeneratesCharacters
import art.galushko.deregex.testsupport.assertMatchesNothing
import art.galushko.deregex.testsupport.assertSyntaxError
import art.galushko.deregex.testsupport.assertUnsupported
import art.galushko.deregex.testsupport.over
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

/** Classes in brackets, the shorthands, and Java intersections. */
class CharacterClassTest {
    @Test
    fun rangesAndSingleCharacters() {
        for (options in BOTH_DIALECTS) {
            assertGeneratesCharacters("[cab]", "abc", options)
            assertGeneratesCharacters("[a-cx]", "abcx", options)
            assertGeneratesCharacters("[a-a]", "a", options)
            assertGeneratesCharacters("[\\-\\]\\^]", "-]^", options)
        }
    }

    @Test
    fun hyphenThatFormsNoRangeIsALiteral() {
        for (options in BOTH_DIALECTS) {
            assertGeneratesCharacters("[a-]", "a-", options)
            assertGeneratesCharacters("[-a]", "a-", options)
            assertGeneratesCharacters("[a-c-e]", "abce-", options)
            assertGeneratesCharacters("[a\\-b]", "ab-", options)
            assertGeneratesCharacters("[\\d-a]", "a0123456789-", options)
        }
        assertGeneratesCharacters("[a-[b]]", "ab-")
    }

    @Test
    fun negatedClassExcludesItsCharacters() {
        for (options in BOTH_DIALECTS) {
            assertGeneratesCharacters("[^a-c]", "de", options.over("abcde"))
            assertGeneratesCharacters("[^\\d]", "a-", options.over("a1-"))
            assertGeneratesCharacters("[^\\D]", "1", options.over("a1-"))
        }
    }

    @Test
    fun javaBracketAfterTheStartIsALiteral() {
        assertGeneratesCharacters("[]a]", "a]")
        assertGeneratesCharacters("[^]]", "a", RegexOptions.DEFAULT.over("a]"))
    }

    @Test
    fun ecmaClassMayBeEmpty() {
        assertMatchesNothing("[]", ECMA_FULL)
        assertGeneratesCharacters("[^]", "a\n", ECMA_FULL.over("a\n"))
    }

    @Test
    fun javaClassMayContainClasses() {
        assertGeneratesCharacters("[a[b-c][x]]", "abcx")
        assertGeneratesCharacters("[a[^b-z]]", "a-", RegexOptions.DEFAULT.over("abz-"))
    }

    @ParameterizedTest
    @ValueSource(strings = ["\\d", "\\D", "\\w", "\\W", "\\s", "\\S", "\\h", "\\H", "\\v", "\\V", ".", "(?s).", "(?d)."])
    fun javaShorthandMatchesTheCharactersOfTheJdk(pattern: String) {
        JdkComparison.assertSameCharacters(pattern, JdkComparison.ALL_CHARACTERS)
    }

    @Test
    fun ecmaShorthands() {
        assertGeneratesCharacters("\\d", "0123456789", ECMA_FULL.over("a0123456789\u0660"))
        assertGeneratesCharacters("\\w", "zA5_", ECMA_FULL.over("zA5_-\u00E9"))
        assertGeneratesCharacters("\\W", "-\u00E9", ECMA_FULL.over("zA5_-\u00E9"))
    }

    /** ECMA counts the byte order mark and every Unicode space as whitespace, but not the next line character. */
    @Test
    fun ecmaWhitespace() {
        val whitespace = "\t\n\u000B\u000C\r \u00A0\u1680\u2000\u2001\u2002\u2003\u2004\u2005\u2006\u2007\u2008\u2009\u200A\u2028\u2029\u202F\u205F\u3000\uFEFF"

        assertThat(Deregex.compile("\\s", ECMA_FULL).values().toList())
            .containsExactlyInAnyOrderElementsOf(whitespace.map(Char::toString))
        assertGeneratesCharacters("\\S", "a\u0085", ECMA_FULL.over("a\u0085$whitespace"))
    }

    @Test
    fun javaQuoteInAClass() {
        assertGeneratesCharacters("[a-\\Qdc\\E]", "abcd")
        assertGeneratesCharacters("[\\Qza\\E-c]", "abcz")
        assertGeneratesCharacters("[\\Qa-z\\E]", "az-")
        assertGeneratesCharacters("[a-\\Q\\E]", "a-")
        assertGeneratesCharacters("[a-\\Q\\Eb]", "ab")
        assertGeneratesCharacters("[\\Q\\E]]", "]")
        assertGeneratesCharacters("[a-\\Qz\\E]", "abcdefghijklmnopqrstuvwxyz")
        assertGeneratesCharacters("[\\Qa\\E-z]", "abcdefghijklmnopqrstuvwxyz")
    }

    @ParameterizedTest
    @ValueSource(strings = ["[\\Q\\E]", "[a-\\Qz]", "[a-\\Q-\\E]", "[a-\\Q\\E-z]"])
    fun javaQuoteThatHidesTheEndOfAClassOrRangeIsInvalid(pattern: String) {
        JdkComparison.assertBothReject(pattern)
    }

    /** `\v` is a class of its own, but as the start or end of a range the JDK reads it as the vertical tab. */
    @ParameterizedTest
    @ValueSource(
        strings = [
            "[\\v]", "[\\v-z]", "[a\\v-]", "[\\v-]", "[\\v-\\r]", "[\\v-\\v]", "[\\t-\\v]", "[\\v\\Q\\E-]", "[\\v\\Q\\E-z]",
            "[\\v-\\Q\\Ez]", "[\\v-[a]]", "(?x)[\\v -]", "(?x)[\\t- \\v]",
        ],
    )
    fun javaVerticalTabInAClassMatchesTheJdk(pattern: String) {
        JdkComparison.assertSameCharacters(pattern, JdkComparison.ALL_CHARACTERS)
    }

    @ParameterizedTest
    @ValueSource(strings = ["[\\v-\\n]", "[a-\\v]", "[\\x0C-\\v]", "[\\v-\\d]", "(?x)[\\v- ]"])
    fun javaVerticalTabInAReversedRangeIsInvalid(pattern: String) {
        JdkComparison.assertBothReject(pattern)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "[a-f&&[d-z]]", "[a-z&&[^aeiou]]", "[\\w&&[^\\d_]]", "[^a-c&&b-d]", "[^a-z&&[b-d]]", "[a-c&&b-d&&c-e]", "[a-z&&a-c&&b]",
            "[a\\d&&[a0]&&]", "[a\\d&&[0-9]]", "[a-z&&[b&]]", "[a-z&&\\&b]", "[a-z&&[b]\\&]", "[a&b&&[a&]]", "[a-z&]", "(?x)[a-z &]", "[!-&&b]", "[!-&&&b]",
            // An intersection may start with its operator.
            "[&&a]", "[&&ab]", "[&&a&&b]", "[&&-a]", "[&&^a]", "[&&[ab]_]",
        ],
    )
    fun javaIntersectionMatchesTheCharactersOfTheJdk(pattern: String) {
        JdkComparison.assertSameCharacters(pattern)
    }

    @Test
    fun javaIntersectionThatIsEmptyMatchesNothing() {
        assertMatchesNothing("[&&a&&b]")
        assertMatchesNothing("[a&&b]")
        assertGenerates("[a&&b]|c", "c")
    }

    @ParameterizedTest
    @CsvSource("[&&],1", "[^&&],2", "[&&&&],1", "[&&&&a],1", "[&&&a],1")
    fun javaIntersectionNeedsAnOperand(pattern: String, index: Int) {
        JdkComparison.assertBothReject(pattern)
        assertSyntaxError(pattern, index, "Empty intersection in character class")
    }

    /** The JDK matches something else than the class says once an `&` is next to the operator `&&`. */
    @ParameterizedTest
    @CsvSource(
        "[a-z&&&b],4", "[a-z&&&],4", "[a-z&&&&b],4", "[a-z&&&[b]],4", "[^a-z&&&b],5", "[a-z&&\\Q\\E&b],4", "(?x)[a-z && & b],9",
    )
    fun javaAmpersandNextToTheOperatorIsUnsupported(pattern: String, index: Int) {
        assertUnsupported(pattern, index, "ambiguous ampersand sequence in character class intersection")
    }

    @ParameterizedTest
    @CsvSource(
        "[a-z&&[b]&],9", "[a-z&&[b]&c],9", "[a-z&&[b]&&[c]&],14", "[^a-z&&[b-d]&],12", "[&&[b]&],6", "(?x)[a-z && [b] &],16",
    )
    fun javaAmpersandAfterANestedOperandIsUnsupported(pattern: String, index: Int) {
        assertUnsupported(pattern, index, "ambiguous single '&' in character class intersection")
    }

    @ParameterizedTest
    @CsvSource("(?x)[a-z & & b],9", "[a-z&\\Q\\E&b],4")
    fun javaOperatorSplitInTwoIsUnsupported(pattern: String, index: Int) {
        assertUnsupported(pattern, index, "ambiguous split '&&' in character class")
    }

    /** After more than one item, the JDK ignores all but the last one when nothing follows the operator. */
    @ParameterizedTest
    @CsvSource(
        "[a\\d&&],4", "[a-c\\d&&],6", "[a[0-9]&&],7", "[^a\\d&&],5", "[\\da&&],4", "[a-c0&&],5", "[[0-9]a&&],7", "[a-z0-9&&],7",
        "[\\d\\s&&],5", "[[a-c][0-2]&&],11", "[a\\u0100&&],8", "[\\u0100a&&],8", "(?iu)[ik&&],8", "(?iu)[ia&&],8", "[a-z&&a\\d&&],9",
        "[a\\d&&\\Q\\E],4", "(?x)[a\\d && ],9", "[a-c&&[a\\d&&]],10",
    )
    fun javaTrailingOperatorAfterSeveralItemsIsUnsupported(pattern: String, index: Int) {
        assertUnsupported(pattern, index, "ambiguous trailing '&&' in character class")
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "[a-z&&]", "[ab&&]", "[\\d&&]", "[a&&]", "[[a-z]&&]", "[\\u0100&&]", "[\\x{10000}&&]", "(?i)[ab&&]", "(?iu)[ab&&]", "(?iu)[a-z&&]",
            "[^ab&&]", "[^a-c&&]", "[^\\d&&]",
        ],
    )
    fun javaTrailingOperatorAfterOneItemMatchesTheJdk(pattern: String) {
        JdkComparison.assertSameCharacters(pattern, JdkComparison.ALL_CHARACTERS)
    }

    /** The JDK drops the items after a nested class when another operator follows them. */
    @ParameterizedTest
    @CsvSource(
        "[^a-z&&[a-c]x&&[xyz]],13", "[a-z&&[a-c]x&&[xyz]],12", "[\\w&&[^a-c]x&&[ab]],12", "[&&[ab]_&&b],8", "[a-z&&[a-c]a-f&&[ax]],14",
        "[a-z&&[a-c]\\d&&[0-9a]],13", "[a-z&&[a-c][d-f]x&&[ax]],17", "[a-z&&[a-c]x[d-f]&&[ax]],17", "[a-z&&[a-c]\\Qx\\E&&[ax]],16",
        "[a-z&&\\Q\\E[a-c]x&&[ax]],16", "[a-z&&[a-c]&&[a-b]x&&[a]],19", "(?x)[a-z && [a-c] x && [xyz]],20", "[[a-z&&[a-c]x&&[xyz]]],13",
    )
    fun javaChainedOperatorAfterANestedClassAndItemsIsUnsupported(pattern: String, index: Int) {
        assertThat(JdkComparison.isValidForJdk(pattern)).isTrue()
        assertUnsupported(pattern, index, "chained '&&' after nested character class with trailing items")
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "[a-z&&x[a-c]&&[xyz]]", "[a-z&&[a-c][x]&&[xyz]]", "[a-z&&[a-c]x]", "[[a-c]x&&[xyz]]", "[a-z&&[a-c]&&[a-b]]",
            "[a-z&&[a-c]\\Q\\E&&[a-b]]", "[&&[a-c][x]&&[ax]]", "[&&x[a-c]&&[ax]]", "[a-z&&[[a-c]x&&[ax]]]",
        ],
    )
    fun javaChainedIntersectionMatchesTheCharactersOfTheJdk(pattern: String) {
        JdkComparison.assertSameCharacters(pattern)
    }

    @ParameterizedTest
    @ValueSource(strings = ["[a-z&&[a-c]x&&[xyz]](", "[a-z&&[a-c]x&&[z-a]]", "[&&[ab]_&&b"])
    fun invalidPatternAfterAnUnsupportedIntersection(pattern: String) {
        JdkComparison.assertBothReject(pattern)
    }

    @Test
    fun ecmaTreatsAmpersandsAsLiterals() {
        assertGeneratesCharacters("[a&&b]", "ab&", ECMA_FULL)
        assertGeneratesCharacters("[a-c&&&b]", "abc&", ECMA_FULL)
        assertGeneratesCharacters("[a-c&&b&]", "abc&", ECMA_FULL)
    }

    @Test
    fun dotAndNegatedClassesStayInsideTheUniverse() {
        val digits = RegexOptions.DEFAULT.over("0123456789")

        assertThat(Deregex.compile("^test.end$", digits).values().toList()).containsExactlyElementsOf(('0'..'9').map { ch -> "test${ch}end" })
        assertGeneratesCharacters("[^0-7]", "89", digits)
        // A character that the pattern names is generated even if the universe does not contain it.
        assertGeneratesCharacters("[a-c5]", "abc5", digits)
    }

    @Test
    fun shorthandPrefersTheUniverse() {
        assertGeneratesCharacters("\\d", "56", RegexOptions.DEFAULT.over("56"))
        assertGeneratesCharacters("\\w", "x_", RegexOptions.DEFAULT.over("x_"))
        // None of the characters is in the universe, so all of them are generated.
        assertGeneratesCharacters("\\d", "0123456789", RegexOptions.DEFAULT.over("abc"))
        assertThat(Deregex.compile("\\w", RegexOptions.DEFAULT.over("!@#")).generate()).isEqualTo("a")
    }

    @Test
    fun whitespaceShorthandsIgnoreTheUniverse() {
        val letters = RegexOptions.DEFAULT.over("abc")

        for (pattern in listOf("\\s", "\\h", "\\v", "[\\s]")) {
            assertThat(Deregex.compile(pattern, letters).values().toList())
                .describedAs(pattern)
                .isEqualTo(Deregex.compile(pattern).values().toList())
        }
    }

    @Test
    fun customSpaceCharactersDefineWhitespace() {
        val tabOnly = RegexOptions.builder().charUniverse(CharUniverse.LATIN_1_PRINTABLE).customSpaceChars("\t").build()
        val spaceAndTab = RegexOptions.builder().customSpaceChars(" \t").build()

        assertThat(Deregex.compile("^[a-z]+\\s+[a-z]+$", tabOnly).generate()).isEqualTo("a\ta")
        assertGeneratesCharacters("\\s", " \t", spaceAndTab)
        assertGeneratesCharacters("\\S", "a\n", spaceAndTab.over("a \t\n"))
        assertThat(Deregex.compile("^\\S+$", spaceAndTab).generateNonMatching()).isEqualTo(" ")
    }

    /** What follows a class that matches nothing cannot be reached, so 25,000 distinct classes behind it cost nothing. */
    @Test
    fun characterClassesAfterAnEmptyClassAreFree() {
        val characters = 300
        val unreachable = (0 until characters).asSequence()
            .flatMap { i -> (i + 1 until characters).asSequence().map { j -> "[^${(0x4E00 + i).toChar()}${(0x4E00 + j).toChar()}]" } }
            .take(25_000)
            .joinToString("")
        val options = RegexOptions.builder().maxPatternLength(200_000).charUniverse(CharUniverse.UNICODE).build()

        assertThat(Deregex.compile("ab|[a&&b]$unreachable", options).values().toList()).containsExactly("ab")
    }
}
