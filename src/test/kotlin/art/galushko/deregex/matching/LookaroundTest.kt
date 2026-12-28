package art.galushko.deregex.matching

import art.galushko.deregex.Cardinality
import art.galushko.deregex.CharUniverse
import art.galushko.deregex.Deregex
import art.galushko.deregex.MatchMode
import art.galushko.deregex.RegexDialect
import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.UnsupportedRegexFeatureException
import art.galushko.deregex.testsupport.BOTH_DIALECTS
import art.galushko.deregex.testsupport.ECMA_FULL
import art.galushko.deregex.testsupport.JAVA_SUBSTRING
import art.galushko.deregex.testsupport.JdkComparison
import art.galushko.deregex.testsupport.PatternOracle
import art.galushko.deregex.testsupport.assertEndsSoon
import art.galushko.deregex.testsupport.assertGenerates
import art.galushko.deregex.testsupport.assertMatchesNothing
import art.galushko.deregex.testsupport.assertUnsupported
import art.galushko.deregex.testsupport.over
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import java.util.regex.Pattern

/**
 * Lookaheads and lookbehinds. The library supports them anywhere if they look at one character. Those that look at more
 * have to stand at the start or the end of the text.
 */
class LookaroundTest {
    @ParameterizedTest
    @EnumSource(MatchMode::class)
    fun oneCharacterLookaroundsMatchTheStringsOfTheJdk(matchMode: MatchMode) {
        val patterns = listOf(
            "a(?=b)b", "a(?!a)[ab]", "[ab](?<=a)b", "[ab](?<!a)b", "(?=a)[ab]*", "(?!a)[ab]*", "[ab]*(?<=a)", "[ab]*(?<!a)", "(?=a)", "(?!a)",
            "(?<=a)", "(?<!a)", "a(?=b)", "a(?!b)", "(?<=a)b", "(?<!a)b", "(?<=a)(?=b)", "(?<!a)(?!b)", "(?<=a)b|ab", "a*(?!a)b*",
            "(?:a(?!b)|b)*", "(?:b(?<!a)|a)+", "(?:a(?!b)|b){2}", "(?:(?<!b)a|b)+", "a(?=[ab])(?!a)b?", "(?!b)(?!a)", "(?!a|b)",
        )

        for (pattern in patterns) {
            JdkComparison.assertSameStrings(pattern, "ab", maxLength = 4, matchMode)
        }
    }

    @ParameterizedTest
    @EnumSource(MatchMode::class)
    fun longerLookaroundsAtTheEdgesMatchTheStringsOfTheJdk(matchMode: MatchMode) {
        val patterns = listOf(
            "^(?=ab)[ab]*\\z", "^(?!ab)[ab]*\\z", "^[ab]*(?<=ab)\\z", "^[ab]*(?<!ab)\\z", "^(?=.*b$)[ab]*", "^(?=.*bb)(?!.*aab)[ab]*\\z", "^(?=(?:a|b)b)",
            "^(?!ab)[ab]", "[ab](?<=ab)\\z", "^(?=.{2}$)", "^(?!.{2,3}$)", "^(?=a(?:a|b)$)[ab]*", "^(?:(?=ab)a)b", "^(?=ab)(?=.*bb)[ab]*(?<!abb)\\z",
            "^[ab]{3,5}(?<!aaa)\\z",
        )

        for (pattern in patterns) {
            JdkComparison.assertSameStrings(pattern, "ab", maxLength = 5, matchMode)
        }
    }

    /** `$` also matches in front of a line terminator at the end, so the length may leave it out. */
    @ParameterizedTest
    @EnumSource(MatchMode::class)
    fun lengthLookaheadBeforeALineTerminatorMatchesTheStringsOfTheJdk(matchMode: MatchMode) {
        for (pattern in listOf("^(?=.{1,3}$)a\\n$", "^(?=.{1,3}$)[a\\n]+", "^(?=.{1,3}\\z)a\\n$", "^(?=.{2}\\Z)a*\\n?\\z")) {
            JdkComparison.assertSameStrings(pattern, "a\n", maxLength = 5, matchMode)
        }
    }

    /** Equal lookarounds are checked only once, which must not merge those that are almost equal. */
    @ParameterizedTest
    @ValueSource(
        strings = [
            "(?=.*a)(?=.*b)(?=.*a)[abA]{2,4}", "(?=.*a)(?!.*a)[ab]*", "(?!.*ab)(?!.*ab)(?!.*ba)[ab]*", "(?=.{1,3}$)(?=.{1,3}$)[ab]*",
            "(?=.{1,3}$)(?=.{1,3}\\z)[ab]*\\n?", "(?=.{1,3}$)(?=.{1,2}$)[ab]*", "(?=.{0,3}$)(?=.{1,3}$)[ab]*", "(?=a{2,}b)(?=a{2,3}b)[ab]*",
            "(?=[ab]a)(?=[aA]a)[abA]*", "(?=(?i)ab)(?=ab)[abA]*", "(?=.*$)(?=(?m).*$)[ab\\n]*", "(?=a(?:b|A))(?=ab|A)[abA]*",
            "(?=ab|bA)(?=bA|ab)(?=ab|bA)[abA]*", "(?=(?:ab)+)(?=(?:ba)+|ab)[ab]*", "[ab]*(?<=ab)(?<=ab)(?<=b)", "(?=ab)[ab]*(?<=ab)",
            "[ab]*(?<!ab)(?<=ab|aa)(?<!ab)",
        ],
    )
    fun repeatedLookaroundsMatchTheStringsOfTheJdk(pattern: String) {
        JdkComparison.assertSameStrings(pattern, "abA\n", maxLength = 4)
    }

    /** One lookahead can remove characters that the next one is about to use. */
    @Test
    fun lookaheadsInEveryOrderMatchTheStringsOfTheJdk() {
        val lookaheads = listOf("(?=[ab]*$)", "(?=[a\\n]{1,3}\\z)", "(?=.{2,3}$)", "(?=[^b]*\\z)", "(?=.*a)", "(?!.*aa)", "(?=(?s:.){0,3}\\z)")

        for (first in lookaheads) {
            for (second in lookaheads) {
                for (third in lookaheads) {
                    JdkComparison.assertSameStrings("$first$second$third[ab\\n]{0,4}", "ab\n", maxLength = 4)
                }
            }
        }
    }

    @Test
    fun passwordPolicies() {
        val signs = "^(?=.*[a-z])(?=.*[A-Z])(?=.*[0-9])(?=.*[@!$%^&*])[A-Za-z0-9@!$%^&*]{8,20}$"
        val otherSigns = "^(?=.*[a-z])(?=.*[A-Z])(?=.*[0-9])(?=.*[@^~])[A-Za-z0-9@^~]{8,20}$"

        assertFirstValues(signs, "aaaaaA0!", "aaaaaA0$", "aaaaaA0%")
        assertFirstValues(otherSigns, "aaaaaA0@", "aaaaaA0^", "aaaaaA0~")
    }

    @Test
    fun lookaheadWithABoundary() {
        for (options in BOTH_DIALECTS) {
            // The digit has to start a word, so `aaa0` does not match.
            assertFirstValues("^(?=.*\\b\\d)[a-z\\d ]{4}$", "aa 0", "aa 1", options = options)
            assertThat(Deregex.compile("^(?=.*\\b\\d)[a-z\\d ]{4}$", options).values().take(15).toList()).doesNotContain("aaa0")
            assertFirstValues("^(?=\\b).", "a", "b", options = options)
        }
    }

    @Test
    fun ecmaLookaheadWithANonWordBoundary() {
        for (matchMode in MatchMode.entries) {
            // In ECMA, unlike in the JDK, the boundary matches in the empty string.
            val options = RegexOptions.ecma262Builder().matchMode(matchMode).build()

            assertThat(Deregex.compile("^(?=\\B)", options).generateNonMatching()).isEqualTo("a")
        }
    }

    @Test
    fun lookaheadWithAMultilineAnchor() {
        for (options in BOTH_DIALECTS) {
            assertGenerates("^(?=(?ms).*^b)a[ab\\n]{2}$", "a\nb", options = options.over("ab\n"))
        }
    }

    /** A lookaround does not know the universe, so it has to consider every character. */
    @Test
    fun lookaroundUsesAllOfUnicode() {
        assertMatchesNothing("^(?!\\p{L})\u00E9$")
        assertGenerates("^(?=\\p{L})\u00E9$", "\u00E9")
    }

    @Test
    fun lookaheadThatExcludesEverything() {
        val generator = Deregex.compile("^(?!a{1,131072}$)a+$")

        assertThat(generator.generateOrNull()).isNull()
        assertThat(generator.cardinality()).isEqualTo(Cardinality.Exact(0.toBigInteger()))
        assertThat(listOf(generator.minLength, generator.maxLength)).containsOnlyNulls()
    }

    @Test
    fun lookaheadThatIsTooLargeFailsInsteadOfBeingIgnored() {
        val options = RegexOptions.DEFAULT.over("ab").toBuilder().maxStates(16).build()

        assertThatThrownBy { Deregex.compile("^(?=[ab]*a[ab]{16})[ab]{20}$", options) }.isInstanceOf(RegexLimitExceededException::class.java)
    }

    /** In a search, a longer lookaround needs an anchor next to it, because the text may go on. `$` allows a line terminator. */
    @Test
    fun longLookaroundInASearchNeedsAnAnchor() {
        assertUnsupported("^ab(?<=ab)$", 3, NOT_AT_THE_END, JAVA_SUBSTRING)
        assertUnsupported("^ab(?<=ab)\\Z", 3, NOT_AT_THE_END, JAVA_SUBSTRING)
        assertUnsupported("(?m)^(?=ab)ab", 5, NOT_AT_THE_START, JAVA_SUBSTRING)
        assertThat(Deregex.compile("^ab(?<=ab)\\z", JAVA_SUBSTRING).generate()).isEqualTo("ab")
        assertThat(Deregex.compile("^ab(?<=ab)$", RegexOptions.ECMA_262).generate()).isEqualTo("ab")
    }

    @ParameterizedTest
    @CsvSource(
        "(((x(?=aa)))),4", "x(?=(((aa)))),1", "(((x(?=a|bb)))),4", "(((x(?=a|)))),4", "'(((x(?=a{1,2}))))',4", "(((x(?=^)))),4",
        "(((x(?=\\Qab\\E)))),4", "(((((?=aa)))))?,4", "(((((?=aa)a))))+,4", "((((?=aa)))|b),3", "^(?:(?=.*\\d)a){2}$,4",
        // With several of them, the error names the leftmost one.
        "x(?=aa)y(?=bb),1", "x(?=aa)y(?<=bb)z,1", "(?=aa)x(?=bb)y(?<=cc),7",
    )
    fun longLookaheadInTheMiddleIsUnsupported(pattern: String, index: Int) {
        assertThat(JdkComparison.isValidForJdk(pattern)).isTrue()
        assertUnsupported(pattern, index, NOT_AT_THE_START)
    }

    @ParameterizedTest
    @CsvSource(
        "((((?<=aa))))x,3", "((((?<=aa)x))),3", "(((((?<=aa)))))?,4", "(a((((?<=aa)))))+,5", "(?<=aa)x(?=bb),0",
    )
    fun longLookbehindInTheMiddleIsUnsupported(pattern: String, index: Int) {
        assertThat(JdkComparison.isValidForJdk(pattern)).isTrue()
        assertUnsupported(pattern, index, NOT_AT_THE_END)
    }

    @Test
    fun repeatedLookaroundIsUnsupportedInJava() {
        assertUnsupported("(((((?=aa)))))+", 14, "Java zero-width conditional repetition")
        assertUnsupported("(((((?<=aa)))))+", 15, "Java zero-width conditional repetition")
    }

    /** In a search, neither of the two is pinned, and the error names the left one. */
    @Test
    fun leftmostLookaroundInASearchIsReported() {
        assertUnsupported("x(?=ab)y(?<=cd)", 1, NOT_AT_THE_START, JAVA_SUBSTRING)
        assertUnsupported("(?=ab)x(?<=cd)", 0, NOT_AT_THE_START, JAVA_SUBSTRING)
        assertUnsupported("(?<=cd)x(?=ab)", 0, NOT_AT_THE_END, JAVA_SUBSTRING)
    }

    @Test
    fun longLookaroundInAGroupInASearchIsUnsupported() {
        assertUnsupported("((((?=aa)x)))", 3, NOT_AT_THE_START, JAVA_SUBSTRING)
        assertUnsupported("(((x(?<=aa))))", 4, NOT_AT_THE_END, JAVA_SUBSTRING)
    }

    @Test
    fun groupsAroundALookaroundAtTheEdge() {
        val full = listOf(
            "((((?=aa)a+)))", "(((a+(?<=aa))))", "(((x(?=a|b))))", "(((x(?=a{1,1}))))", "(((x(?=\\Qa\\E))))", "x(?=(((a))))", "x(?=(((a|b))))",
        )
        val search = listOf("(((^(?=aa)a+)))", "(((a+(?<=aa)\\z)))")

        full.forEach { pattern -> JdkComparison.assertSameStrings(pattern, "ax", maxLength = 4) }
        search.forEach { pattern -> JdkComparison.assertSameStrings(pattern, "ax", maxLength = 4, MatchMode.SUBSTRING) }
        assertThat(Deregex.compile("(((a+(?<=aa)$)))", RegexOptions.ECMA_262).withLength(0, 2).values().toList()).containsExactly("aa")
    }

    /** A group that repeats once is the same as its content, so what is at the edge stays there. */
    @Test
    fun lookaheadInAGroupThatRepeatsOnce() {
        for (options in BOTH_DIALECTS) {
            assertFirstValues("^(?:(?=.*\\d).{4,}){1}$", "aaa0", options = options)
            assertFirstValues("^(?:(?:(?=.*\\d).{4,}){1}){1}$", "aaa0", options = options)
        }
    }

    /** Neither the kind nor the number of groups around a part may change whether the library supports the pattern. */
    @ParameterizedTest
    @ValueSource(
        strings = [
            "<x|(?<=aa)>", "(?:^<x>)*", "<^>(?=ab)", "<(?=aa)((?=bb)c)*>", "<x(?<=aa)()*>", "<x>(?=aa)", "(?<=aa)<x>", "<(^|a)*>",
            "<(?=aa)x(?<=bb)>", "^<(?=aa)x(?<=bb)>", "<(?=aa)x(?<=bb)>y", "y<(?=aa)x(?<=bb)>", "<(?=a)(?=aa)>", "^<(?=a)(?=aa)>", "<(?=aa)^>",
            "<^(?=aa)>", "<(?<=aa)>$", "<(?<=aa)\\z>", "<\\z(?<=aa)>", "<(?m:^)>(?=ab)", "(?:<(?=a)>)*", "(?:<a?>)*", "(?<=aa)<a?>", "<a?>(?=aa)",
            "<(?<=aa)(){1,1}>", "(?:<^>){1,1}(?=ab)", "(?:<^>){0,1}(?=ab)", "x(?=<(?:a|b)>)", "x(?=<(?:a|bb)>)", "(?<=<a{1000000}>{3000})",
            "(?<=<\\uD83D\\uDE00{0}>)", "(?<=<()*>)", "(?<=<a{0}>)", "(?<=<^|a>)", "(?<=<^a>)", "(?<=<(?:^|a){0,2}>)", "(?<=<(?=a)>)", "<(?<=(?=a))>",
            "<(?<=a{2147483647}a)>", "<(?<=\\Qab\\E{0})>", "x(?=<\\Qa\\E>)",
        ],
    )
    fun groupsDoNotChangeWhatIsSupported(template: String) {
        val configurations = MatchMode.entries.flatMap { matchMode -> BOTH_DIALECTS.map { options -> options.toBuilder().matchMode(matchMode).build() } }
        // Quotes and scoped flags mean something else in ECMA.
        val javaOnly = listOf("\\Q", "(?m:", "\\z").any { part -> part in template }

        for (options in configurations.filterNot { options -> javaOnly && options.dialect == RegexDialect.ECMA_262 }) {
            // A template marks a part with angle brackets, except where they belong to a lookbehind.
            val wrapped = { open: String, close: String -> template.replace(Regex("(?<!\\?)<"), open).replace(">", close) }

            assertThat(supportOf(wrapped("(((", ")))"), options))
                .describedAs("%s in %s", template, options)
                .isEqualTo(supportOf(wrapped("(?:", ")"), options))
        }
    }

    /** In ECMA, `\Z` allows any line terminator at the end, while `$` and `\z` allow none. */
    @ParameterizedTest
    @ValueSource(strings = ["\n", "\r", "\r\n", "\u0085", "\u2028", "\u2029"])
    fun ecmaLookaheadBeforeALineTerminator(terminator: String) {
        for (options in listOf(ECMA_FULL, RegexOptions.ECMA_262)) {
            assertGenerates("^(?=a\\Z)a$terminator", "a$terminator", options = options)
            assertMatchesNothing("^(?=a$)a$terminator", options)
            assertMatchesNothing("^(?=a\\z)a$terminator", options)
        }
    }

    /** The JDK reads a lookbehind unit by unit, which goes wrong with surrogate pairs. */
    @ParameterizedTest
    @CsvSource(
        "\uD835\uDC00(?<=\\p{L}),2", "\uD835\uDC00(?<!\\p{L}),2", "\uD83D\uDE00(?<=\\x{1F600}),2", "\uD83D\uDE00(?<=\uD83D\uDE00),2",
        "a\uD835\uDC00(?<=a\\p{L}),3", "\uD83D\uDE00(?<=.),2", "a\uD83D\uDE00(?<=a[^x]),3", "a(?<=\\p{L}),1", "((((?<=[[[\\pL&&\\pL]]])))),3",
        "(?<=[\\pN&&\\pL])(?<=[\\pL&&\\pL])y,15",
    )
    fun javaLookbehindForASurrogatePairIsUnsupported(pattern: String, index: Int) {
        assertUnsupported(pattern, index, SURROGATE_PAIR_FEATURE)
    }

    @Test
    fun javaLookbehindForSingleUnitsAfterASurrogatePair() {
        assertGenerates("$GRINNING(?<!-)", GRINNING)
        assertGenerates("^(?:a|$GRINNING)(?:b|c)(?<!ab)$", "ac", "${GRINNING}b", "${GRINNING}c")
        PatternOracle.assertDoesNotMatch(
            "^(?:a|$GRINNING)(?:b|c)(?<!ab)$",
            Deregex.compile("^(?:a|$GRINNING)(?:b|c)(?<!ab)$").generateNonMatching(),
        )
    }

    @Test
    fun ecmaLookbehindForASurrogatePair() {
        val boldA = "\uD835\uDC00"

        assertGenerates("$boldA(?<=\\p{L})", boldA, options = ECMA_FULL)
        assertMatchesNothing("$boldA(?<!\\p{L})", ECMA_FULL)
        assertGenerates("$GRINNING(?<=\\u{1F600})", GRINNING, options = ECMA_FULL)
        assertGenerates("$GRINNING(?<=$GRINNING)", GRINNING, options = ECMA_FULL)
        assertGenerates("a$boldA(?<=a\\p{L})", "a$boldA", options = ECMA_FULL)
    }

    /** Whether a class can match a surrogate pair follows from the set of its characters, not from how it is written. */
    @ParameterizedTest
    @ValueSource(
        strings = [
            // Classes without a character above U+FFFF.
            "-", "\\s", "\\d", "\\p{Zs}", "\\p{InBasic_Latin}", "\\p{Cc}", "\\P{all}", "(?U:\\s)", "[\\p{IsGreek}&&\\p{Lu}]", "[\\p{L}&&\\p{Nd}]",
            "[^\\H]", "[^\\x{10000}-\\x{10FFFF}]", "[\\H&&[^\\H]]", "[^\\S&&\\D]", "[^[^a]&&[^b]]", "[a&&b[^c]]", "[\\pL&&\\pN]", "[\\pL&&[^\\pL]]",
            "[\\pL&&\\p{ASCII}]", "[\\p{Lu}&&\\x{10428}-\\x{1044F}]", "[\\pN&&\uD801\uDC00]", "[^\\PL[\\pL]]", "[\\p{IsDeseret}&&\\p{IsGothic}]",
            "[\\p{InEmoticons}&&\\pL]", "(?U:[\\s&&\\W])", "(?i:[\\x{10428}&&\\p{IsGreek}])", "[^\\p{L}\\P{L}]", "[^\\P{Zs}&&\\D]",
            "[^\\P{ASCII}&&\\H]", "(?U:[^\\S&&\\V])", "[^[^a&&b]]", "[^[^a]&&\\D&&[^b]]", "[^\\D&&]", "[^\\P{Zs}&&\\H]", "[^\\D]",
            // Classes with one.
            ".", "\\S", "\\p{L}", "\\p{Nd}", "\\P{Zs}", "\uD83D\uDE00", "(?U:\\d)", "(?U:\\w)", "[^x]", "[\\pL&&\\pL]", "[\\pL&&\\p{Lu}]",
            "[\\p{L}&&[^\\p{ASCII}]]", "[\\p{L}&&[^\\p{Lu}]]", "[\\pL&&\\p{IsLatin}]", "[\\p{IsGreek}&&\\pN]", "[^\\pL&&\\pL&&\\p{Lu}]",
            "[^\\PL&&[^\\p{Lu}]]", "[\\p{Lu}&&\\x{10400}-\\x{10410}]", "[\\x{E000}-\\x{10010}&&\\pL]", "[\\pL&&\uD801\uDC00]",
            "[\\p{IsEmoji}&&\\Qa\uD83D\uDE00\\E]", "[\\pL&&]", "[&&\\pL&&\\pL]", "[\\H&&\\pL]", "(?U:[\\w&&\\d])", "(?iu:[\\p{Ll}&&\\x{10400}])",
            "[\\p{all}&&\\p{Lu}]", "[^\\P{L}]", "[^\\x{10000}-\\x{10001}]", "[^\\x{10000}]", "[^\\p{L}&&\\p{Nd}]", "[\\p{L}\\p{Nd}]",
            "[^[^\\p{L}\\P{L}]]", "(?U:[^\\D&&\\W])", "[^a&&b]", "[^[^\\S&&\\D]]", "[^\\Q\uD83D\uDE00a\\E]",
        ],
    )
    fun javaLookbehindSupportsExactlyTheClassesOfSingleUnits(charClass: String) {
        val matcher = Pattern.compile(charClass).matcher("")
        val matchesAPair = (0x10000..Character.MAX_CODE_POINT).any { codePoint -> matcher.reset(Character.toString(codePoint)).matches() }

        if (matchesAPair) {
            assertUnsupported("(?<=$charClass)", 0, SURROGATE_PAIR_FEATURE)
        } else {
            JdkComparison.assertSameCharacters("(?s:.)(?<=$charClass)")
        }
    }

    @Test
    fun javaLookbehindWithThousandsOfListedCharacters() {
        val ideographs = { offset: Int -> (0 until 4_000).joinToString("") { i -> Character.toString(0x20000 + 2 * i + offset) } }
        val even = ideographs(0)
        val odd = ideographs(1)
        val oneEven = Character.toString(0x20000 + 2 * 2_345)
        val options = RegexOptions.builder().maxPatternLength(65_536).build()

        for (empty in listOf("[$even&&$odd]", "[[^$even]&&\\p{IsHan}&&[$even]]", "[\\pN[$even]&&\\p{Lu}[$odd]]", "[$even&&\\p{IsHan}&&\\p{So}]")) {
            assertMatchesNothing("a(?<=$empty)", options)
        }
        for (other in listOf("[$even&&$odd$oneEven]", "[[^$even]&&\\p{IsHan}&&[$odd]]", "[\\pN[$even]&&\\p{Lu}[$odd$oneEven]]", "[^$even$odd]")) {
            assertUnsupported("a(?<=$other)", 1, SURROGATE_PAIR_FEATURE, options)
        }
    }

    @Test
    fun javaLookbehindFindsTheOnlyPairInALongClass() {
        val codePoint = { value: Int -> Character.toString(value) }
        val empty = (0 until 500).joinToString("") { i -> "[${codePoint(0x10000 + 10 * i)}&&${codePoint(0x10005 + 10 * i)}]" }

        assertMatchesNothing("a(?<=[$empty])")
        assertUnsupported("a(?<=[$empty[${codePoint(0x10FFFD)}&&${codePoint(0x10FFFD)}]])", 1, SURROGATE_PAIR_FEATURE)
    }

    @Test
    fun customSpaceCharactersDecideWhatALookbehindMatches() {
        val spaceAndFace = RegexOptions.builder().customSpaceChars(" $GRINNING").build()
        val space = RegexOptions.builder().customSpaceChars(" ").build()

        assertThat(unsupportedLookbehinds(spaceAndFace)).containsExactly("\\s", "[^\\S]", "[\\s&&\\p{IsEmoji}]", "[\\S&&\\x{1F601}]")
        assertThat(unsupportedLookbehinds(space)).containsExactly("[\\S&&\\x{1F600}]", "[\\S&&\\x{1F601}]")
    }

    @Test
    fun customSpaceCharactersAtTheEndOfARange() {
        val lastOfThePlane = RegexOptions.builder().customSpaceChars(Character.toString(0x1FFFF)).build()

        assertUnsupported("a(?<=[\\s&&\\x{10000}-\\x{1FFFF}])", 1, SURROGATE_PAIR_FEATURE, lastOfThePlane)
        assertMatchesNothing("a(?<=[\\s&&\\x{10000}-\\x{1FFFE}])", lastOfThePlane)
        assertUnsupported("a(?<=[\\S&&\\x{1FFFE}-\\x{1FFFF}])", 1, SURROGATE_PAIR_FEATURE, lastOfThePlane)
        assertMatchesNothing("a(?<=[\\S&&\\x{1FFFF}])", lastOfThePlane)
    }

    /** The JDK rejects some of these lookbehinds and answers wrongly for others. */
    @ParameterizedTest
    @CsvSource(
        "a(?<=a+b*),1", "a(?<=a*b*),1", "ab(?<=a+b+),2", "aa(?<!a+b*),2", "a(?<=(?:a|b)+),1", "'ab(?<=a{1,2147483647}b{0,5})',2", "a(?<=a*),1",
        "a(?<=a+),1", "'a(?<=a{0,})',1", "a(?<=(?:a+){0}),1", "'a(?<=(?:aa){1,1073741824})',1",
        "'a(?<=a{0,1000000000}b{0,1000000000}c{0,1000000000})',1",
    )
    fun javaLookbehindWithoutAMaximumLengthIsUnsupported(pattern: String, index: Int) {
        assertUnsupported(pattern, index, "Java unbounded lookbehind")
    }

    @Test
    fun javaLookbehindWithAMaximumLength() {
        assertGenerates("ab(?<=ab)", "ab")
        assertGenerates("a(?<!-)", "a")
        assertGenerates("aaa(?<=a{1,5})", "aaa")
        assertGenerates("a(?<=a?b?)", "a")
        assertGenerates("a(?<=a{1,2147483647})", "a")
    }

    @Test
    fun ecmaLookbehindMayHaveAnyLength() {
        assertGenerates("a(?<=a+b*)", "a", options = ECMA_FULL)
        assertGenerates("a(?<=a*b*)", "a", options = ECMA_FULL)
        assertGenerates("ab(?<=a+b+)", "ab", options = ECMA_FULL)
        assertMatchesNothing("aa(?<!a+b*)", ECMA_FULL)
        assertGenerates("a(?<=(?:a|b)+)", "a", options = ECMA_FULL)
        assertGenerates("ab(?<=a{1,2147483647}b{0,5})", "ab", options = ECMA_FULL)
    }

    /** Every such lookbehind adds a condition on the previous character. The limit is 256 different previous characters. */
    @Test
    fun manyDifferentLookbehinds() {
        val pattern = { count: Int -> (0 until count).joinToString("|") { i -> (0x0100 + i).toChar().let { ch -> "$ch(?<=$ch)x" } } }

        assertGenerates(pattern(60), *Array(60) { i -> "${(0x0100 + i).toChar()}x" })
        assertThatThrownBy { Deregex.compile(pattern(260)) }.isInstanceOfSatisfying(RegexLimitExceededException::class.java) { error ->
            assertThat("${error.limitName} ${error.limit}").isEqualTo("leftContexts 256")
        }
    }

    /** If each lookahead went through the whole automaton again, this would take minutes. */
    @Test
    fun manyLookaheadsForTheLength() {
        val options = RegexOptions.builder().maxPatternLength(1_048_576).maxOutputLength(131_070).maxStates(65_536).build()

        assertEndsSoon { Deregex.compile("^${"(?=.*$)".repeat(50_000)}[a-z]{130000}", options) }
    }

    @Test
    fun manyEqualLookaheads() {
        val options = RegexOptions.builder().maxPatternLength(1_048_576).maxOutputLength(2_000).build()

        assertEndsSoon {
            assertThat(Deregex.compile("^${"(?=.*b)".repeat(40_000)}[ab]{2000}", options).generate()).isEqualTo("a".repeat(1_999) + "b")
        }
    }

    /** A part that the universe makes impossible still has to be supported. */
    @Test
    fun universeDoesNotChangeWhatIsSupported() {
        for (universe in listOf(CharUniverse.ASCII_PRINTABLE, CharUniverse.ASCII, CharUniverse.UNICODE, CharUniverse.ofChars("a"))) {
            val options = ECMA_FULL.toBuilder().charUniverse(universe).build()

            assertUnsupported("^(?:a|[^\\x00-\\x7F](?=bc)bc)$", 18, NOT_AT_THE_START, options)
        }
    }

    private companion object {
        const val NOT_AT_THE_START: String = "lookahead that is not at the start of the input"
        const val NOT_AT_THE_END: String = "lookbehind that is not at the end of the input"

        private const val GRINNING: String = "\uD83D\uDE00"
        private const val SURROGATE_PAIR_FEATURE: String = "Java lookbehind matching supplementary code points"

        private fun assertFirstValues(pattern: String, vararg expected: String, options: RegexOptions = RegexOptions.DEFAULT) {
            val generator = Deregex.compile(pattern, options)

            assertThat(generator.values().take(expected.size).toList()).describedAs(pattern).containsExactly(*expected)
            generator.values().take(20).forEach { value -> PatternOracle.assertMatches(pattern, value) }
            PatternOracle.assertDoesNotMatch(pattern, generator.generateNonMatching())
        }

        private fun supportOf(pattern: String, options: RegexOptions): String = try {
            "supported: ${Deregex.compile(pattern, options).withLength(0, 3).values().take(20).toList()}"
        } catch (e: UnsupportedRegexFeatureException) {
            e.feature
        }

        private fun unsupportedLookbehinds(options: RegexOptions): List<String> = listOf(
            "\\s", "[^\\S]", "[\\s&&\\p{IsEmoji}]", "[\\s&&\\pL]", "[\\s&&[^\\x{1F600}]]", "[\\S&&\\x{1F600}]", "[\\S&&\\x{1F601}]",
        ).filter { charClass -> supportOf("a(?<=$charClass)", options) == SURROGATE_PAIR_FEATURE }
    }
}
