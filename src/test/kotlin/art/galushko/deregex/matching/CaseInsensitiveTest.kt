package art.galushko.deregex.matching

import art.galushko.deregex.Deregex
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.testsupport.ECMA_FULL
import art.galushko.deregex.testsupport.JAVA_SUBSTRING
import art.galushko.deregex.testsupport.JdkComparison
import art.galushko.deregex.testsupport.PatternOracle
import art.galushko.deregex.testsupport.assertGenerates
import art.galushko.deregex.testsupport.assertGeneratesCharacters
import art.galushko.deregex.testsupport.assertMatchesNothing
import art.galushko.deregex.testsupport.escaped
import art.galushko.deregex.testsupport.over
import art.galushko.deregex.testsupport.overUnicode
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.util.regex.Pattern

/**
 * The flag `i`, which Java applies to ASCII letters unless `u` is set too.
 * Many Unicode letters have more than one counterpart: k also matches the Kelvin sign U+212A, and s the long s U+017F.
 */
class CaseInsensitiveTest {
    @Test
    fun flagAppliesToItsScope() {
        assertGenerates("(?i)a", "a", "A")
        assertGenerates("(?i:a)(?-i:A)", "aA", "AA")
        assertGenerates("(?i)a(?-i)b", "ab", "Ab")
        assertGenerates("(?i:a)b", "ab", "Ab", options = ECMA_FULL)
    }

    @Test
    fun javaFoldsOnlyAsciiWithoutTheFlagU() {
        assertGenerates("(?i)\u00E9", "\u00E9")
        assertGeneratesCharacters("(?i)[k\u00E9]", "kK\u00E9")
        assertGenerates("(?u)\u00E9", "\u00E9")
    }

    @ParameterizedTest
    @CsvSource("k,3", "i,4", "s,3", "[a-z],56", "\u00DF,1", "\u1E9E,2", "\u00E9,2", "\\x{10428},2")
    fun javaUnicodeFoldingMatchesTheCharactersOfTheJdk(atom: String, count: Int) {
        assertThat(Deregex.compile("(?iu)$atom").values().count()).isEqualTo(count)
        JdkComparison.assertSameCharacters("(?iu)$atom", JdkComparison.ALL_CHARACTERS)
    }

    /** The counterparts of the counterparts of a character do not belong to it, not even in a range. */
    @ParameterizedTest
    @ValueSource(
        strings = [
            "[\\x{3C1}-\\x{3DB}]", "[\\x{391}-\\x{3AB}]", "[A-Z]", "[a-z]", "[\\x{0390}-\\x{03FF}]", "[\\x{212A}-\\x{212A}]", "[\\x{212A}]",
            "[\\x{017F}-\\x{017F}]", "[\\x{017F}]", "[^a-z]", "[^\\x{391}-\\x{3AB}]", "[\\x{E0}-\\x{FF}&&[^\\x{E9}]]",
            // No case mapping leads from below U+10000 to above it or back.
            "[\\x{10000}-\\x{10FFFF}]", "[\\x{E000}-\\x{FFFF}]", "[\\x{0}-\\x{FFFF}]", "[\\x{10400}-\\x{10427}]",
        ],
    )
    fun javaUnicodeFoldingOfARangeMatchesTheCharactersOfTheJdk(range: String) {
        JdkComparison.assertSameCharacters("(?iu)$range", JdkComparison.ALL_CHARACTERS)
        JdkComparison.assertSameCharacters("(?i)$range", JdkComparison.ALL_CHARACTERS)
    }

    /** Compares each of the more than 2,800 characters that have a case mapping, as a literal and in a class, with the JDK. */
    @Test
    fun everyCasedCharacterFoldsLikeInTheJdk() {
        val cased = JdkComparison.ALL_CHARACTERS.filter { codePoint -> caseMappings(codePoint).size > 1 }
        val related = cased.flatMap(::caseMappings).distinct().groupBy(::caseKey)
        val differences = cased.filter { codePoint ->
            val candidates = related.getValue(caseKey(codePoint)).map(Character::toString)
            val value = Character.toString(codePoint)
            listOf("(?iu)$value", "(?iu)[$value]").any { pattern ->
                val jdk = Pattern.compile(pattern)
                Deregex.compile(pattern).values().toSet() != candidates.filter { candidate -> jdk.matcher(candidate).matches() }.toSet()
            }
        }

        assertThat(cased).hasSizeGreaterThan(2_800)
        assertThat(differences.map { codePoint -> escaped(Character.toString(codePoint)) }).isEmpty()
    }

    /** The flag `U` implies `u`, and clearing either of them clears both for case mappings. */
    @ParameterizedTest
    @ValueSource(
        strings = [
            "(?iu)(?-U:\u00E9)", "(?U)(?-u)(?i)\u00E9", "(?iU)(?-u:\u00E9)", "(?iu)(?-u:\u00E9)", "(?iU)(?-U:\u00E9)", "(?U-u)(?i)\u00E9",
            "(?u-U)(?i)\u00E9", "(?iu)(?-U:[\u00E9])", "(?iU)(?-u:[\u00E9])",
        ],
    )
    fun javaClearingAUnicodeFlagEndsUnicodeFolding(pattern: String) {
        assertGenerates(pattern, "\u00E9")
        PatternOracle.assertDoesNotMatch(pattern, "\u00C9")
    }

    @ParameterizedTest
    @ValueSource(strings = ["(?iu)(?-U:[\u00E9-\u00EA])", "(?iU)(?-u:[\u00E9-\u00EA])"])
    fun javaClearingAUnicodeFlagEndsUnicodeFoldingOfRanges(pattern: String) {
        assertGeneratesCharacters(pattern, "\u00E9\u00EA")
    }

    @Test
    fun javaFlagForUnicodeClassesImpliesUnicodeFolding() {
        assertThat(Deregex.compile("(?iU)\u00E9").values().toList()).containsExactlyInAnyOrder("\u00E9", "\u00C9")
        assertThat(Deregex.compile("(?iU)(?-U)(?u)\u00E9").values().toList()).containsExactlyInAnyOrder("\u00E9", "\u00C9")
    }

    @Test
    fun javaClearingTheFlagForUnicodeCaseKeepsUnicodeClasses() {
        val digits = RegexOptions.DEFAULT.over("5\u0660")
        val letters = RegexOptions.DEFAULT.over("aA\u00E9\u00C9")

        assertGeneratesCharacters("(?U)(?-u:\\d)", "5\u0660", digits)
        assertGeneratesCharacters("(?U)(?-U:\\d)", "5", digits)
        assertThat(Deregex.compile("(?iU)(?-u:\\p{Lower})", letters).values().toList())
            .containsExactlyInAnyOrder("a", "A", "\u00E9", "\u00C9")
        PatternOracle.assertMatches("(?iU)(?-u:\\p{Lower})", "\u00C9")
    }

    /**
     * The JDK matches a run of two or more literals as one string, and only there does the sharp s U+00DF match
     * the capital sharp s U+1E9E.
     */
    @ParameterizedTest
    @MethodSource("sharpSInARun")
    fun javaSharpSInARunMatchesTheCapitalSharpS(pattern: String, input: String) {
        assertThat(sharpSValues(pattern, input)).contains(input)
        PatternOracle.assertMatches(pattern, input)
    }

    @ParameterizedTest
    @MethodSource("sharpSOutsideARun")
    fun javaSharpSOutsideARunDoesNotMatchTheCapitalSharpS(pattern: String, input: String) {
        assertThat(sharpSValues(pattern, input)).doesNotContain(input)
        PatternOracle.assertDoesNotMatch(pattern, input)
    }

    @Test
    fun javaSharpSInAWord() {
        val street = Deregex.compile("(?iu)^stra\u00DFe$")
        val values = street.values().toList()

        // s has 3 forms; t, r, a, and e have 2 each; the sharp s has 2.
        assertThat(values).hasSize(3 * 2 * 2 * 2 * 2 * 2).contains("STRA\u1E9EE", "stra\u1E9Ee", "stra\u00DFe")
        values.forEach { value -> PatternOracle.assertMatches("(?iu)^stra\u00DFe$", value) }
        PatternOracle.assertDoesNotMatch("(?iu)^stra\u00DFe$", street.generateNonMatching())
    }

    @Test
    fun javaSharpSInALookaround() {
        assertMatchesNothing("(?iu)^(?!\u00DFa)[\u1E9E]a$")
        assertMatchesNothing("(?iu)^(?!stra\u00DFe$)stra[\u1E9E]e$")
        assertThat(sharpSValues("(?iu)..(?<=\u00DFa)", "\u1E9Ea")).contains("\u1E9Ea")
        assertThat(sharpSValues("(?iu).(?<=\u00DF)", "\u1E9E")).doesNotContain("\u1E9E")
    }

    @Test
    fun javaSharpSInNonMatchingValues() {
        // Whatever the first part leaves out, the other parts match.
        assertThat(Deregex.compile("(?isu)\u00DFa|[^\u1E9E]a|.[^a]|.").withLength(2, 2).generateNonMatchingOrNull()).isNull()
        assertThat(Deregex.compile("(?isu)\u00DFa|[^\u1E9E]a|.[^a]|.|.{3,}|^$").generateNonMatchingOrNull()).isNull()
        assertThat(Deregex.compile("(?isu)\u00DF|[^\u1E9E]").withLength(1, 1).generateNonMatching()).isEqualTo("\u1E9E")
        PatternOracle.assertDoesNotMatch("(?isu)\u00DF|[^\u1E9E]", "\u1E9E")
    }

    /** `\B` matches inside a surrogate pair unless a character above U+FFFF could start a match, which a sharp s does not change. */
    @ParameterizedTest
    @ValueSource(strings = ["(?iu)\\B|\u00DF", "(?iu)\\B|\u00DFa", "(?iu)\\B|a\u00DF", "(?iu)\\B|\u00DF\u00DF"])
    fun javaSharpSInASearchInsideASurrogatePair(pattern: String) {
        val input = "a\uD83D\uDE00a"
        val options = JAVA_SUBSTRING.over("a\uD83D\uDE00")

        assertThat(Deregex.compile(pattern, options).withLength(4, 4).values().toList()).contains(input)
        PatternOracle.assertMatches(pattern, input, options.matchMode)
    }

    @Test
    fun ecmaFoldsAllOfUnicode() {
        assertThat(Deregex.compile("(?i)k", ECMA_FULL).values().toList()).containsExactlyInAnyOrder("k", "K", "\u212A")
        assertThat(Deregex.compile("(?i)[\u212A]", ECMA_FULL).values().toList()).containsExactlyInAnyOrder("k", "K", "\u212A")
        assertThat(Deregex.compile("(?i)\u00E9", ECMA_FULL).values().toList()).containsExactlyInAnyOrder("\u00E9", "\u00C9")
        assertThat(Deregex.compile("(?i)i", ECMA_FULL).values().toList()).containsExactlyInAnyOrder("i", "I")
    }

    @Test
    fun ecmaSharpSMatchesTheCapitalSharpS() {
        for (pattern in listOf("(?i)\u00DF", "(?i)\u1E9E", "(?i)[\u00DF]", "(?i)[\u1E9E]")) {
            assertThat(Deregex.compile(pattern, ECMA_FULL).values().toList()).describedAs(pattern).containsExactlyInAnyOrder("\u00DF", "\u1E9E")
        }
        assertThat(Deregex.compile("(?i)\u00DFa", ECMA_FULL).values().toList())
            .containsExactlyInAnyOrder("\u00DFa", "\u00DFA", "\u1E9Ea", "\u1E9EA")
    }

    /** With the flag `i`, the long s and the Kelvin sign are word characters, because s and k are. */
    @Test
    fun ecmaWordCharactersIncludeTheirCounterparts() {
        val options = ECMA_FULL.over("a!\u017F\u212A")
        val words = Deregex.compile("(?i:\\w)", ECMA_FULL.overUnicode()).values().toList()

        assertThat(words).hasSize(26 + 26 + 10 + 1 + 2).contains("\u017F", "\u212A")
        assertGenerates("(?i:\\W)", "!", options = options)
        assertGenerates("\\W", "!", "\u017F", "\u212A", options = options)
    }

    @Test
    fun ecmaWordBoundariesKnowTheCounterparts() {
        val options = ECMA_FULL.over("a!\u017F\u212A")

        assertGenerates("^(?i:\\b)\\u{017F}(?i:\\b)$", "\u017F", options = options)
        assertGenerates("^(?i:\\b)\\u{212A}(?i:\\b)$", "\u212A", options = options)
        assertMatchesNothing("^(?-i:\\b)\\u{017F}(?-i:\\b)$", options)
        assertMatchesNothing("^a(?i:\\b)\\u{212A}$", options)
        assertGenerates("^a(?i:\\B)\\u{212A}$", "a\u212A", options = options)
        assertGenerates("(?i)^\\b\\u{017F}\\b$", "s", "S", "\u017F", options = options)
        assertGenerates("^a\\b\\u{212A}$", "a\u212A", options = options)
    }

    /** The complement is folded after it is formed, so that A is there as a counterpart of a. */
    @Test
    fun ecmaNegatedPropertyIncludesCounterparts() {
        assertGenerates("(?i)^\\P{Lu}$", "a", "A", options = ECMA_FULL.over("Aa\u0130"))
    }

    companion object {
        private const val S: String = "\u00DF"
        private const val CAPITAL: String = "\u1E9E"
        private const val GRINNING: String = "\uD83D\uDE00"

        private fun caseMappings(codePoint: Int): Set<Int> =
            setOf(codePoint, Character.toUpperCase(codePoint), Character.toLowerCase(codePoint), Character.toTitleCase(codePoint))

        /** The same number for all characters that the JDK could treat as equal. */
        private fun caseKey(codePoint: Int): Int = Character.toLowerCase(Character.toUpperCase(codePoint))

        /** The values with the length of [input], from a universe of its characters. */
        private fun sharpSValues(pattern: String, input: String): List<String> {
            val generator = Deregex.compile(pattern, RegexOptions.DEFAULT.over("$input$S${CAPITAL}a")).withLength(input.length, input.length)
            val values = generator.values().toList()

            values.forEach { value -> PatternOracle.assertMatches(pattern, value) }
            generator.generateNonMatchingOrNull()?.let { value -> PatternOracle.assertDoesNotMatch(pattern, value) }
            return values
        }

        @JvmStatic
        fun sharpSInARun(): List<Arguments> = listOf(
            arguments("(?iu)${S}a", "${CAPITAL}a"),
            arguments("(?iu)a$S", "a$CAPITAL"),
            arguments("(?iu)$S\\Qa\\E", "${CAPITAL}a"),
            arguments("(?iu)\\Q$S\\Ea", "${CAPITAL}a"),
            arguments("(?iu)\\Q${S}a\\E", "${CAPITAL}a"),
            arguments("(?iu)$S\\Q\\Ea", "${CAPITAL}a"),
            arguments("(?iu)$S\\x61", "${CAPITAL}a"),
            arguments("(?iu)\\x{DF}a", "${CAPITAL}a"),
            arguments("(?iux)$S a", "${CAPITAL}a"),
            arguments("(?iux)$S#c\na", "${CAPITAL}a"),
            arguments("(?iu)${S}aa+", "${CAPITAL}aa"),
            arguments("(?iu)(${S}a)", "${CAPITAL}a"),
            arguments("(?iu)$S$GRINNING", "$CAPITAL$GRINNING"),
            arguments("(?iu)a$S|b", "a$CAPITAL"),
            arguments("(?iu)$S\\ta", "$CAPITAL\ta"),
            arguments("(?iu)$S\\-", "$CAPITAL-"),
            arguments("(?iu)(?=${S}a)..", "${CAPITAL}a"),
            arguments("(?iU)${S}a", "${CAPITAL}a"),
            arguments("(?iU)a$S", "a$CAPITAL"),
            arguments("(?iu)\\Q${S}ba\\E*", "${CAPITAL}b"),
            arguments("(?iu)\\Q${S}ba\\E*", "${CAPITAL}ba"),
            arguments("(?iu)$S\\Qab\\E*", "${CAPITAL}a"),
            arguments("(?iu)$S\\Qab\\E*", "${CAPITAL}ab"),
            arguments("(?iu)$S$S", "$CAPITAL$CAPITAL"),
            arguments("(?iu)$S$S", "$CAPITAL$S"),
            arguments("(?iu)$S$S", "$S$CAPITAL"),
            arguments("(?iu)$S$S$S*", "$CAPITAL$CAPITAL"),
            arguments("(?iu)a${S}a?", "a$CAPITAL"),
            arguments("(?iu)a${S}a?", "a${CAPITAL}a"),
            arguments("(?iu)(${S}a)+", "${CAPITAL}a"),
            arguments("(?iu:${S}a)", "${CAPITAL}a"),
        )

        @JvmStatic
        fun sharpSOutsideARun(): List<Arguments> = listOf(
            arguments("(?iu)$S", CAPITAL),
            arguments("(?iu)${S}a*", "${CAPITAL}a"),
            arguments("(?iu)${S}a*", CAPITAL),
            arguments("(?iu)${S}a+", "${CAPITAL}a"),
            arguments("(?iu)a$S*", "a$CAPITAL"),
            arguments("(?iu)ab$S*", "ab$CAPITAL"),
            arguments("(?iu)$S{1}a", "${CAPITAL}a"),
            arguments("(?iu)a$S{1}", "a$CAPITAL"),
            arguments("(?iu)$S()a", "${CAPITAL}a"),
            arguments("(?iu)$S(?:a)", "${CAPITAL}a"),
            arguments("(?iu)(?:$S)a", "${CAPITAL}a"),
            arguments("(?iu)$S^a", "${CAPITAL}a"),
            arguments("(?iu)$S\\Ba", "${CAPITAL}a"),
            arguments("(?iu)$S.", "${CAPITAL}a"),
            arguments("(?iu)$S[a]", "${CAPITAL}a"),
            arguments("(?iu)$S|b", CAPITAL),
            arguments("(?iu)$S(?i)a", "${CAPITAL}a"),
            arguments("(?iu)$S(?m)a", "${CAPITAL}a"),
            arguments("(?iu)$S(?-u)a", "${CAPITAL}a"),
            arguments("(?-u)a(?u)$S", "a$CAPITAL"),
            arguments("(?-i)a(?i)$S", "a$CAPITAL"),
            arguments("(?i)(?-u)a(?u)$S", "a$CAPITAL"),
            arguments("(?u)(?-i)a(?i)$S", "a$CAPITAL"),
            arguments("(?iu)\\Q${S}a\\E*", "${CAPITAL}a"),
            arguments("(?iu)\\Q${S}a\\E*", CAPITAL),
            arguments("(?iu)\\Q${S}a\\E+", "${CAPITAL}a"),
            arguments("(?iu)\\Qa$S\\E*", "a$CAPITAL"),
            arguments("(?iu)$S\\Qa\\E*", "${CAPITAL}a"),
            arguments("(?iu)$S\\Q\\E", CAPITAL),
            arguments("(?iu)$S\\Q", CAPITAL),
            arguments("(?iu)$S$S*", CAPITAL),
            arguments("(?iu)$S$S*", "$CAPITAL$S"),
            arguments("(?iu)$S$S*", "$S$CAPITAL"),
            arguments("(?iu)$S$S$S*", "$CAPITAL$CAPITAL$CAPITAL"),
            arguments("(?iu)$S$S$S*", "$S$S$CAPITAL"),
            arguments("(?iu)a(?m)$S", "a$CAPITAL"),
            arguments("(?iU)$S", CAPITAL),
            arguments("(?i)${S}a", "${CAPITAL}a"),
            arguments("(?u)${S}a", "${CAPITAL}a"),
            arguments("${S}a", "${CAPITAL}a"),
        )
    }
}
