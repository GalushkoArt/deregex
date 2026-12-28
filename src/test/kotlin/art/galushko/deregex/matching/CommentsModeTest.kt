package art.galushko.deregex.matching

import art.galushko.deregex.Deregex
import art.galushko.deregex.testsupport.ECMA_FULL
import art.galushko.deregex.testsupport.JdkComparison
import art.galushko.deregex.testsupport.PatternOracle
import art.galushko.deregex.testsupport.assertGenerates
import art.galushko.deregex.testsupport.assertGeneratesCharacters
import art.galushko.deregex.testsupport.assertUnsupported
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource

/** The flag `(?x)`, which lets a pattern contain whitespace and comments. The JDK skips them in surprising places. */
class CommentsModeTest {
    @Test
    fun whitespaceAndCommentsAreSkipped() {
        assertGenerates("(?x) a # comment\n b", "ab")
        assertGenerates("(?x) a # comment\n b", "ab", options = ECMA_FULL)
        assertGenerates("(?x)a\\ b", "a b")
        assertGenerates("(?x)a\\#b", "a#b")
        assertGenerates("(?x)a # ( [ *\n", "a")
    }

    @Test
    fun commentEndsAtALineBreak() {
        assertGenerates("(?x)a#comment\rb", "ab")
        assertGenerates("(?x)a#comment\u0085b", "a\u0085b")
        // With (?d), only a line feed ends a line.
        assertGenerates("(?xd)a#comment\rb", "a")
        assertGenerates("(?xd)a#comment\nb", "ab")
    }

    @ParameterizedTest
    @MethodSource("tokensWithTrivia")
    fun triviaIsSkippedInsideTokens(pattern: String, expected: String) {
        assertGenerates(pattern, expected)
    }

    @ParameterizedTest
    @ValueSource(strings = ["(?x i)a", "(?x\ti)a", "(?x#comment\ni)a", "(?x i#c\n:a)", "(?x)(?i -x:a)", "(?x)( ?i:a)"])
    fun triviaIsSkippedInsideFlagGroups(pattern: String) {
        assertGenerates(pattern, "a", "A")
    }

    @Test
    fun triviaIsSkippedAroundQuantifiers() {
        assertGenerates("(?x)a {2} ", "aa")
        assertGenerates("(?x)a{1 2 , 1 3 }", "a".repeat(12), "a".repeat(13))
        assertGenerates("(?x)a{1, 2} ?", "a", "aa")
        assertThat(Deregex.compile("(?x)a+ ?").withLength(1, 2).values().toList()).containsExactly("a", "aa")
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "(?x)a{ 2}", "(?x)a{ 1 2 }", "(?x)( ? = a )a", "(?x)( ? < n a > x )", "(?x)(? =a)a", "(?x)(? <n>a)", "(?x)(? <=a)b",
            "(?x)(?-x :a)", "(?x)(?-x i)a", "(?x)(?i-x :a)", "(?x)(?-x#c\n:a)", "(?x-x :a)", "(?i x)a",
            "(?x)\\p{ Is Latin }", "(?x)\\P{ L }", "(?x)\\p{L }", "\\p{ L}", "(?x)\\c ", "(?x)[\\c ]",
        ],
    )
    fun triviaIsNotSkippedEverywhere(pattern: String) {
        JdkComparison.assertBothReject(pattern)
    }

    @ParameterizedTest
    @ValueSource(strings = ["(?x)\\p{ L}", "(?x)\\p{\tL}", "(?x)\\p{#c\nL}", "(?x)\\p {L}", "(?x)\\P{ L}"])
    fun triviaIsSkippedBeforePropertyNames(pattern: String) {
        JdkComparison.assertSameStrings(pattern, alphabet = "aA0!", maxLength = 1)
    }

    @Test
    fun triviaIsSkippedInsideCharacterClasses() {
        assertGeneratesCharacters("(?x)[a b]", "ab")
        assertGeneratesCharacters("(?x)[a #comment ]\nb]", "ab")
        assertGeneratesCharacters("(?x)[ ]]", "]")
        assertGeneratesCharacters("(?x)[ \\Q\\E]]", "]")
        assertGeneratesCharacters("(?x)[ ^]", "^")
        assertGeneratesCharacters("(?x)[ \\Q\\E^]", "^")
        assertGeneratesCharacters("(?x)[\\Q\\E ^]", "^")
        assertGenerates("(?x)[ ^]]", "^]")
        assertGeneratesCharacters("(?x)[ ^-a]", "a^_`")
    }

    @ParameterizedTest
    @ValueSource(strings = ["(?x)[\\Q\\E^]", "(?x)[^ ]", "(?x)[ ]", "(?x)[ \\Q\\E]"])
    fun bracketAfterTriviaIsALiteral(pattern: String) {
        JdkComparison.assertBothReject(pattern)
    }

    /** A caret negates a class only directly after the bracket. An empty quote between them does not count, whitespace does. */
    @ParameterizedTest
    @ValueSource(
        strings = [
            "(?x)[ ^a]", "(?x)[#c\n^a]", "(?x)[ \\Q\\E^a]", "(?x)[\\Q\\E ^a]", "(?x)[\\Q\\E#c\n^a]", "(?x)[\\Q\\E \\Q\\E^a]",
            "(?x)[^ a]", "(?x)[\\Q\\E^a]", "(?x)[\\Q\\E\\Q\\E^a]", "(?x)[^#c\n a]", "(?x)[^\\Q\\E a]",
            "(?x)[^ ]]", "(?x)[\\Q\\E^]]", "(?x)[a&&[ ^b]]", "(?x)[a&&[ \\Q\\E^b]]", "(?x)[a&&[^ b]]", "(?x)[a&&[\\Q\\E^b]]",
        ],
    )
    fun caretNegatesOnlyDirectlyAfterTheBracket(pattern: String) {
        JdkComparison.assertSameStrings(pattern, alphabet = "ab^] ", maxLength = 1)
    }

    /** After a hyphen, the JDK looks at the next character before it skips whitespace, so the range ends at the bracket. */
    @ParameterizedTest
    @ValueSource(strings = ["(?x)[1- ]]", "(?x)[1 - ]]", "(?x)[1- #c\n]]", "(?x)[1-\\Q\\E ]]", "(?x)[1- a]"])
    fun rangeMayEndAfterTrivia(pattern: String) {
        JdkComparison.assertSameCharacters(pattern)
    }

    @Test
    fun rangeMayEndAtANestedBracketAfterTrivia() {
        // The class is the range from `1` to `[` and the letter `a`. The second closing bracket is a literal.
        val values = Deregex.compile("(?x)[1- [a]]").values().toList()

        assertThat(values).containsExactlyInAnyOrderElementsOf((('1'..'[') + 'a').map { ch -> "$ch]" })
        values.forEach { value -> PatternOracle.assertMatches("(?x)[1- [a]]", value) }
    }

    @Test
    fun hyphenBeforeTheClosingBracketIsALiteral() {
        assertGeneratesCharacters("(?x)[1-]", "1-")
        assertGeneratesCharacters("(?x)[1 -]", "1-")
        assertGeneratesCharacters("(?x)[1-\\Q\\E]", "1-")
        assertGeneratesCharacters("(?x)[1-[a]]", "a1-")
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "(?x)[1- ]", "(?x)[1 - ]", "(?x)[1- #c\n]", "(?x)[1-#c\n]", "(?x)[1- \\Q\\E]", "(?x)[1-\\Q\\E ]",
            "(?x)[a- ]", "(?x)[a- ]]", "(?x)[a- [b]]",
        ],
    )
    fun rangeThatSwallowsTheClosingBracketIsInvalid(pattern: String) {
        JdkComparison.assertBothReject(pattern)
    }

    /** The JDK drops the ampersand or treats it as an operator, depending on what follows the skipped whitespace. */
    @ParameterizedTest
    @MethodSource("ampersandsBeforeTrivia")
    fun ampersandBeforeTriviaInAClassIsUnsupported(pattern: String, index: Int) {
        assertUnsupported(pattern, index, "ambiguous single '&' followed by trivia in (?x) character class")
    }

    @Test
    fun ampersandWithoutTriviaBehindItIsALiteral() {
        assertGeneratesCharacters("(?x)[&]", "&")
        assertGeneratesCharacters("(?x)[\\& b]", "b&")
        assertGeneratesCharacters("(?x)[a&b]", "ab&")
        assertGeneratesCharacters("(?x)[a &b]", "ab&")
        assertGeneratesCharacters("(?x)[&\\Q\\Eb]", "b&")
        assertGeneratesCharacters("(?x)[\\Q&\\E b]", "b&")
        assertGeneratesCharacters("[a & b]", "ab& ")
        assertGeneratesCharacters("(?x)[a-c &]", "abc&")
    }

    /** The JDK applies the quote before it removes the comment, so the comment ends at another place than it seems. */
    @ParameterizedTest
    @MethodSource("quotesAcrossCommentEnds")
    fun quoteThatOutlivesItsCommentIsUnsupported(pattern: String, index: Int) {
        assertUnsupported(pattern, index, QUOTE_ACROSS_COMMENT_END)
    }

    @ParameterizedTest
    @ValueSource(strings = ["(?x)a#\\Qx\nb\\E(", "(?x)[a # \\Q\nb]", "(?x)(a # \\Q\n)", "(?x)a # \\Q\nb\\E\\E"])
    fun quoteThatOutlivesItsCommentCanBreakThePattern(pattern: String) {
        JdkComparison.assertBothReject(pattern)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "(?x)a # \\\\Q here\nb*", "(?x)a # \\\\\\\\Q here\nb*", "(?x)a # \\Q\\E\nb*", "(?x)a # \\Q\\\\E\nb*", "(?x)a # \\Q\\\\\\E\nb*",
            "(?x)a # \\Q\\Q\\E\nb*", "(?x)a # \\\\\\Q\\E\nb*", "(?x)a # \\Q\\\\\\E\\\\Q\nb*", "(?xd)a # \\Q\r\\E\nb*", "(?x)a # \\E\nb*",
            "(?x)a # literal \\Q.\\E here\nb*", "(?x)a # \\\nb*",
        ],
    )
    fun quoteThatEndsInsideItsCommentIsSkipped(pattern: String) {
        val shortest = Deregex.compile(pattern).withLength(1, 3).values().toList()

        assertThat(shortest).containsExactly("a", "ab", "abb")
        shortest.forEach { value -> PatternOracle.assertMatches(pattern, value) }
    }

    companion object {
        private const val QUOTE_ACROSS_COMMENT_END: String = "quoted sequence \\Q spanning end of (?x) comment"

        @JvmStatic
        fun tokensWithTrivia(): List<Arguments> = listOf(
            arguments("(?x)\\01 2", "\n"),
            arguments("(?x)\\0 1 2", "\n"),
            arguments("(?x)\\01#comment\n2", "\n"),
            arguments("(?x)[\\01 2]", "\n"),
            arguments("(?x)\\x 41", "A"),
            arguments("(?x)\\x4 1", "A"),
            arguments("(?x)\\x{ 4 1 }", "A"),
            arguments("(?x)\\x {41}", "A"),
            arguments("(?x)[\\x 41]", "A"),
            arguments("(?x)\\u00 41", "A"),
            arguments("(?x)\\u 0 0 4 1", "A"),
            arguments("(?x)[\\u00 41]", "A"),
            arguments("(?x)\\c a", "!"),
            arguments("(?x)\\c\ta", "!"),
            arguments("(?x)\\c#comment\na", "!"),
            arguments("(?x)[\\c a]", "!"),
            arguments("(?x)[\\c ]]", "\u001D"),
            arguments("(?x)\\c \\", "\u001C"),
            arguments("(?x)\\c \\Q\\E a", "!"),
            arguments("(?x)a{1 2}", "a".repeat(12)),
            arguments("(?x)a{1#c\n2}", "a".repeat(12)),
            arguments("(?x)a \\Q\\E {2}", "aa"),
            arguments("(?x)a{\\Q\\E2}", "aa"),
            arguments("(?x)( ? : a )", "a"),
            arguments("(?x)(?<n a>x)", "x"),
            arguments("(?x)( ?<n a>x)", "x"),
            arguments("(?x)( ?=a)a", "a"),
            arguments("(?x)(?-x\\Q\\E:a)", "a"),
        )

        @JvmStatic
        fun ampersandsBeforeTrivia(): List<Arguments> = listOf(
            arguments("(?x)[& -]", 5),
            arguments("(?x)[a & [0-9]]", 7),
            arguments("(?x)[a & b]", 7),
            arguments("(?x)[^& b]", 6),
            arguments("(?x)[& ]", 5),
            arguments("(?x)[ab& ]", 7),
            arguments("(?x)[&\tb]", 5),
            arguments("(?x)[&\nb]", 5),
            arguments("(?x)[&#comment\nb]", 5),
            arguments("(?x)[&\\Q\\E b]", 5),
            arguments("(?x)[& -!]", 5),
            arguments("(?x)[& # \\Q\nb\\E]", 5),
        )

        @JvmStatic
        fun quotesAcrossCommentEnds(): List<Arguments> = listOf(
            arguments("(?x)a # \\Q here\nb*", 8),
            arguments("(?x)a # \\\\\\Q here\nb*", 10),
            arguments("(?x)a#\\Qx\nb\\E", 6),
            arguments("(?x)a#\\Q\n", 6),
            arguments("(?x)a # \\Q", 8),
            arguments("(?x)a # \\Q\\E \\Q here\nb*", 13),
            arguments("(?x)a # \\Q\\\\\\E\\Q\nb*", 14),
            arguments("(?x)a # \\Q\r\nb*", 8),
            arguments("(?x)a # \\Q\r\\E\nb*", 8),
            arguments("(?xd)a # \\Q\r\nb*", 9),
            arguments("(?x)a # \\Q\u0085b*", 8),
            arguments("(?x)a # \\Q\u2028b*", 8),
            arguments("(?x)a # \\Q\u2029b*", 8),
            arguments("(?x)[a # \\Q\nb\\E]", 9),
            arguments("(?x)(a # \\Q\nb\\E)", 9),
            arguments("(?x)a#\\Qx\n(\\E", 6),
        )
    }
}
