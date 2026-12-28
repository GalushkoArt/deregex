package art.galushko.deregex.matching

import art.galushko.deregex.Deregex
import art.galushko.deregex.MatchMode
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.testsupport.ECMA_FULL
import art.galushko.deregex.testsupport.JAVA_SUBSTRING
import art.galushko.deregex.testsupport.JdkComparison
import art.galushko.deregex.testsupport.PatternOracle
import art.galushko.deregex.testsupport.assertGenerates
import art.galushko.deregex.testsupport.assertMatchesNothing
import art.galushko.deregex.testsupport.over
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.util.regex.Pattern

/** The anchors `^`, `$`, `\A`, `\Z`, and `\z`, and the word boundaries `\b` and `\B`. */
class AnchorAndBoundaryTest {
    @ParameterizedTest
    @EnumSource(MatchMode::class)
    fun javaAnchorsMatchTheStringsOfTheJdk(matchMode: MatchMode) {
        val anchored = listOf(
            "^a", "a$", "\\Aa", "a\\Z", "a\\z", "^a$", "^$", "\\A\\z", "^a$\\z", "^a\\Z$", "a*^", "a*^a", "(a|^)a", "a$\\n", "a$\\r\\n?", "a\\Z\\r\\n",
            "a$[\\r\\n]*", "\\Z\\n", "$\\n*", "a\\r$", "(?:a|$)\\n",
        )
        val patterns = anchored + anchored.flatMap { pattern -> listOf("(?m)$pattern", "(?d)$pattern", "(?md)$pattern") }

        for (pattern in patterns) {
            JdkComparison.assertSameStrings(pattern, "a\r\n\u0085", maxLength = 3, matchMode)
        }
    }

    @ParameterizedTest
    @EnumSource(MatchMode::class)
    fun javaMultilineAnchorsMatchTheStringsOfTheJdk(matchMode: MatchMode) {
        val options = RegexOptions.DEFAULT.toBuilder().customSpaceChars("\r\n").build()
        val patterns = listOf("(?m)^", "(?m)$", "(?m)\\r^\\n", "(?m)\\r$\\n", "(?m)[\\s\\S]^a", "(?m)a$[\\s\\S]", "(?m)^^a$$", "(?m:^)a|a$", "(?m)$^")

        for (pattern in patterns) {
            JdkComparison.assertSameStrings(pattern, "a\r\n", maxLength = 4, matchMode, base = options)
        }
    }

    @ParameterizedTest
    @EnumSource(MatchMode::class)
    fun javaWordBoundariesMatchTheStringsOfTheJdk(matchMode: MatchMode) {
        val patterns = listOf(
            "\\b", "\\B", "\\ba", "a\\b", "\\Ba", "a\\B", "\\b.\\b", "\\B.\\B", "a\\b.", ".\\B.", "(?:\\b|a)-", "^\\b", "\\b$", "\\B\\z", "\\b\\B",
            "(?U)\\b.\\b", "(?U)\\B.", "(?i)\\b.", "\\b(?:a|-)\\b", "(?s)\\B.",
        )

        for (pattern in patterns) {
            // A letter, a digit outside ASCII, a sign, and a combining accent.
            JdkComparison.assertSameStrings(pattern, "a\u0660-\u0301", maxLength = 3, matchMode)
        }
    }

    @Test
    fun anchorInTheMiddleOfAPattern() {
        assertGenerates("^abc$\\n", "abc\n")
        assertGenerates("a\\Z\\r\\n", "a\r\n")
        assertGenerates("a*^b", "b")
        assertGenerates("(a|^)b", "b", "ab")
        assertGenerates("a\$b*", "a")
        assertMatchesNothing("a^b")
        assertMatchesNothing("a\\z\\n")
    }

    @Test
    fun severalEndAnchorsMatchWhereAllOfThemDo() {
        val options = JAVA_SUBSTRING.over("ab\r\n")

        assertThat(Deregex.compile("^a$\\z", options).withLength(1, 2).values().toList()).containsExactly("a")
        assertThat(Deregex.compile("^a\\Z$", options).withLength(1, 3).values().toList()).containsExactly("a", "a\n", "a\r", "a\r\n")
    }

    /** By default, a carriage return ends a line too. */
    @Test
    fun javaUnixLinesEndWithLineFeedsOnly() {
        val options = JAVA_SUBSTRING.over("a\r\n")

        assertThat(Deregex.compile("a\\r$", options).withLength(3, 3).values().toList()).containsExactly("aa\r", "a\r\r", "\na\r", "\ra\r")
        assertThat(Deregex.compile("(?d)a\\r$", options).withLength(3, 3).values().toList()).containsExactly("aa\r", "a\r\n", "\na\r", "\ra\r")
    }

    @Test
    fun multilineAnchorFindsALineThatTheUniverseCanEnd() {
        val options = JAVA_SUBSTRING.over("a\n")

        assertThat(Deregex.compile("(?m)^a$", options).withLength(2, 2).values().toList()).containsExactly("a\n", "\na")
        assertThat(Deregex.compile("(?m)[\\s\\S]^a", RegexOptions.DEFAULT.over("a\n")).generate()).isEqualTo("\na")
    }

    /**
     * Without the flag `U`, the word characters of the JDK are those of ASCII and, next to `\b`, the combining marks that
     * follow a letter or digit of any script.
     */
    @ParameterizedTest
    @MethodSource("boundariesNextToCombiningMarks")
    fun javaWordBoundaryNextToACombiningMark(pattern: String, value: String, matches: Boolean) {
        if (matches) {
            assertGenerates(pattern, value)
        } else {
            assertMatchesNothing(pattern)
            PatternOracle.assertDoesNotMatch(pattern, value)
        }
    }

    /** `\B` also matches between the halves of a pair, so it matches every string of four units in which no other place does. */
    @Test
    fun nonWordBoundaryMatchesInsideASurrogatePair() {
        for (options in listOf(RegexOptions.ECMA_262, JAVA_SUBSTRING)) {
            val generator = Deregex.compile("\\B|^....$", options)

            assertThat(generator.withLength(4, 4).generateNonMatchingOrNull()).isNull()
            PatternOracle.assertDoesNotMatch("\\B|^....$", generator.withLength(3, 3).generateNonMatching(), MatchMode.SUBSTRING)
        }
        assertThat(Deregex.compile("(?U)\\B|^....$", JAVA_SUBSTRING).withLength(4, 4).generateNonMatchingOrNull()).isNull()
    }

    /** After such a match, a dot matches the second half in Java, but never in ECMA. */
    @Test
    fun dotAfterANonWordBoundaryInsideASurrogatePair() {
        assertThat(Deregex.compile("(?s)\\B.|^....$", JAVA_SUBSTRING).withLength(4, 4).generateNonMatchingOrNull()).isNull()

        val value = Deregex.compile("(?s)\\B.|^....$", RegexOptions.ECMA_262).withLength(4, 4).generateNonMatching()

        assertThat(value).hasSize(4)
        assertThat(value.codePointCount(0, value.length)).isEqualTo(3)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "\\B", "\\b", "(?U)\\B", "(?U)\\b", "^", "$", "(?m)^", "(?m)$", "\\B|^....$", "\\B|a", "(?i)\\B", "(?<!a)(?!a)", "\\B|x[^a]", "\\B.",
        ],
    )
    fun javaSearchNextToASurrogatePairMatchesTheJdk(pattern: String) {
        val linearB = "\uD800\uDC00"
        val boldA = "\uD835\uDC00"
        val grinning = "\uD83D\uDE00"
        val inputs = listOf(
            linearB, "a${linearB}a", "a${boldA}a", "a${grinning}a", "!$linearB!", "!$boldA!", "$linearB\n", "\n$linearB",
        )
        val generated = inputs.filter { input ->
            input in Deregex.compile(pattern, JAVA_SUBSTRING.over(input)).withLength(input.length, input.length).values()
        }

        assertThat(generated).isEqualTo(inputs.filter { input -> PatternOracle.matches(pattern, input, MatchMode.SUBSTRING) })
    }

    /** Automata with many states take another path through the compiler. */
    @ParameterizedTest
    @ValueSource(strings = ["\\ba{600}$", "\\ba{600}\\Z", "\\ba{600}\\z", "(?d)\\ba{600}$", "(?m)\\ba{600}$"])
    fun endAnchorAfterALongRepeat(anchored: String) {
        val pattern = "$anchored[\\r\\n\u0085]{0,2}"
        val terminators = listOf("", "\n", "\r", "\r\n", "\n\r", "\n\n", "\u0085", "\r\r", "\r\u0085", "\u0085\r", "\n\u0085", "\u0085\n", "\u0085\u0085")
        val jdk = Pattern.compile(pattern)

        assertThat(Deregex.compile(pattern).values().toList())
            .containsExactlyInAnyOrderElementsOf(terminators.map { end -> "a".repeat(600) + end }.filter { value -> jdk.matcher(value).matches() })
    }

    @Test
    fun ecmaAnchors() {
        assertGenerates("^a$", "a", options = ECMA_FULL)
        assertGenerates("\\Aa\\z", "a", options = ECMA_FULL)
        assertMatchesNothing("a$\\n", ECMA_FULL)
        assertGenerates("(?m)a$\\n^a", "a\na", options = ECMA_FULL)
    }

    companion object {
        @JvmStatic
        fun boundariesNextToCombiningMarks(): List<Arguments> = listOf(
            arguments("a\\b\\u0301", "a\u0301", false),
            arguments("a\\u0301\\b", "a\u0301", true),
            arguments("_\\b\\u0301", "_\u0301", true),
            arguments("_\\u0301\\b", "_\u0301", false),
            arguments("-\\u0301\\b", "-\u0301", false),
            arguments("\u00E9\\b\\u0301", "\u00E9\u0301", true),
            arguments("\u00E9\\u0301\\b", "\u00E9\u0301", true),
            arguments("\uD835\uDC00\\b\\u0301", "\uD835\uDC00\u0301", false),
            arguments("\uD835\uDC00\\u0301\\b", "\uD835\uDC00\u0301", false),
            arguments("a\\b\uD800\uDDFD", "a\uD800\uDDFD", false),
            arguments("a\uD800\uDDFD\\b", "a\uD800\uDDFD", false),
            // U+0903 is a mark that takes space, which does not count.
            arguments("\u00E9\\b\\u0903", "\u00E9\u0903", false),
            arguments("(?U)\u00E9\\b\\u0301", "\u00E9\u0301", false),
            arguments("(?u)\u00E9\\b\\u0301", "\u00E9\u0301", true),
            arguments("(?U:\u00E9\\B\\u0301)(?-U:\\b)", "\u00E9\u0301", true),
        )
    }
}
