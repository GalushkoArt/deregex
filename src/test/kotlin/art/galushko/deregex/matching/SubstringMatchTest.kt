package art.galushko.deregex.matching

import art.galushko.deregex.Deregex
import art.galushko.deregex.MatchMode
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.testsupport.BruteForceOracle
import art.galushko.deregex.testsupport.JAVA_SUBSTRING
import art.galushko.deregex.testsupport.JdkComparison
import art.galushko.deregex.testsupport.PatternOracle
import art.galushko.deregex.testsupport.assertEndsSoon
import art.galushko.deregex.testsupport.escaped
import art.galushko.deregex.testsupport.over
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

/** [MatchMode.SUBSTRING], in which a pattern may match anywhere in a value. */
class SubstringMatchTest {
    @Test
    fun matchMayBeSurroundedByTheUniverse() {
        val generator = Deregex.compile("b", JAVA_SUBSTRING.over("ab"))

        assertThat(generator.values().take(7).toList()).containsExactly("b", "ab", "ba", "bb", "aab", "aba", "abb")
        assertThat(generator.generateNonMatching()).isEqualTo("a")
        assertThat(generator.withLength(2, 2).generateNonMatching()).isEqualTo("aa")
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "a", "ab", "a|b", "a*", "a+", "(?:ab){2}", "^a", "a$", "^ab$", "a.b", "[^a]", "(a|ab)(b|)", "a{2,3}", "", "(?:)|a", "a^b", "a$|^b", "b*a?$",
            // Optional parts at the edges make no difference for whether there is a match.
            "a?b?x+a?b?", "a?b?(x|b)a?", "a?x+ab+b?", "a?x+b?", "(?:a?)x(?:b?)", "a?(?:b|x)?", "(?:a|b?)x",
        ],
    )
    fun searchMatchesTheStringsOfTheJdk(pattern: String) {
        JdkComparison.assertSameStrings(pattern, "abx", maxLength = 4, MatchMode.SUBSTRING)
    }

    @Test
    fun shortestMatchesLeaveOutOptionalParts() {
        assertThat(valuesOfLength("a?b?x+c?d?", 1)).containsExactly("x")
        assertThat(valuesOfLength("a?b?(x|y)c?d?", 1)).containsExactly("x", "y")
        assertThat(valuesOfLength("a?x+yz+b?", 3)).containsExactly("xyz")
        assertThat(valuesOfLength("a?x+b?", 1)).containsExactly("x")
    }

    /** The surrounding characters come from the universe, even if the pattern itself matches others. */
    @Test
    fun surroundingCharactersStayInTheUniverse() {
        val pairs = Deregex.compile("[\\x00-\\x7F]", RegexOptions.ECMA_262).withLength(2, 2).values().toList()
        val triples = Deregex.compile("[\\t-z]", RegexOptions.ECMA_262).withLength(3, 3).values().take(5_000).toList()

        // One of the 128 ASCII characters next to one of the 95 printable ones, on either side.
        assertThat(pairs).hasSize(95 * 128 + 128 * 95 - 95 * 95).allMatch { value -> value.any { ch -> ch in PRINTABLE } }
        assertThat(triples.first()).isEqualTo("aaa")
        assertThat(triples).allMatch { value -> value.count { ch -> ch in PRINTABLE } >= 2 }
        assertThat(Deregex.compile("[\\s\\S]", RegexOptions.ECMA_262).withLength(5, 5).generate()).isEqualTo("aaaaa")
    }

    @Test
    fun charactersBeforeAMatchStayInTheUniverse() {
        // The range has 137 characters, 30 of which are printable ASCII, from a to the tilde.
        val anywhere = Deregex.compile("[a-\u00E9]x", RegexOptions.ECMA_262).withLength(3, 3).values().toList()
        val atTheEnd = Deregex.compile("[a-\u00E9]x$", RegexOptions.ECMA_262).withLength(3, 3).values().toList()

        // A match in front and a match at the end, minus the values with both, such as `axx`.
        assertThat(anywhere).hasSize(95 * 137 + 137 * 95 - 30)
        assertThat(atTheEnd).hasSize(95 * 137)
        assertThat(atTheEnd.filter { value -> value.endsWith("\u00E9x") }.map { value -> value.first() }).containsExactlyInAnyOrderElementsOf(PRINTABLE)
    }

    /**
     * With an empty alternative, every string matches, but only those from the universe or from the other alternatives
     * may be generated.
     */
    @ParameterizedTest
    @CsvSource(
        "(?:|\u00E9),1,\u00E9", "a*|\u00E9,1,\u00E9", "'(?:|\\t)',1,'\t'", "'\\d*|\\s+',5,'\n'", "'(?:|a{5000}|\u00E9)',1,\u00E9",
        "a*(?:|\u00E9)b*,1,\u00E9",
    )
    fun emptyAlternativeKeepsTheOthers(pattern: String, additional: Int, example: String) {
        assertThat(valuesOfLength(pattern, 1)).hasSize(PRINTABLE.count() + additional).contains(example)
    }

    @Test
    fun ecmaEmptyAlternativeKeepsTheOthers() {
        // ECMA has 25 whitespace characters, and the default universe contains only the space.
        assertThat(valuesOfLength("[a-z]*|\\s", 1, RegexOptions.ECMA_262)).hasSize(PRINTABLE.count() + 24).contains("\t", "\u00A0")
        // The only character of this universe has two units, so just the letter fits.
        assertThat(valuesOfLength("|a", 1, RegexOptions.ECMA_262.over("\uD83D\uDE00"))).containsExactly("a")
    }

    /** If every optional part cost a pass over all others, this would take minutes. */
    @Test
    fun manyOptionalParts() {
        val options = RegexOptions.ecma262Builder().maxPatternLength(131_072).build()

        assertEndsSoon {
            val generator = Deregex.compile("a?".repeat(50_000), options)

            assertThat(generator.minLength).isZero()
            assertThat(generator.generate()).isEmpty()
            assertThat(generator.withLength(1, 1).generate()).isEqualTo("a")
        }
    }

    /**
     * The JDK has two ways to look for a match. If the pattern contains a character above U+FFFF, or a letter that may match
     * one with the flags `iu`, it steps over whole surrogate pairs. Otherwise, it tries every unit, and `\B` matches between
     * the halves of a pair.
     */
    @ParameterizedTest
    @ValueSource(
        strings = [
            "(?iu)b?\\B", "(?iu)b*\\B", "(?iu)b{0,2}\\B", "(?iu)b{0}\\B", "(?iu)b|\\B", "(?iu)b+|\\B", "(?iu)b{1,2}|\\B", "(?iu)b\\B|\\B",
            "(?iu)(?:b)c|\\B", "(?iu)b(?:c)|\\B", "(?iu)a+b|\\B", "(?iu)1b?|\\B", "(?iu)b1?|\\B", "(?iu)\\Qb\\E|\\B", "(?iu)\\Qb\\E?\\B",
            "(?iu)b\\Q\\E?\\B", "(?iu)\\Qb1\\E?|\\B", "(?iu)a(?iu)b|\\B", "(?iu)\\x62|\\B", "(?iu)\\u00e9?\\B", "(?iu)\\u017f?\\B", "(?iU)b?\\B",
            "(?iu)\\B|[k]", "(?iu)\\B|[i]", "(?iu)\\B|[I]", "(?iu)\\B|[K]", "(?iu)\\B|[S]", "(?iu)\\B|[s]", "(?iu)\\B|[\\u00B5]",
            "(?iu)\\B|[\\u00C5]", "(?iu)\\B|[\\u00E5]", "(?iu)\\B|[\\u00FF]", "(?iu)\\B|[\\u0100]", "(?iu)\\B|[k1]", "(?iu)\\B|[1k]",
            "(?iu)\\B|[k&&1]", "(?iu)\\B|[[k]]", "(?iu)\\B|[\\Qk\\E]", "(?iu)\\B|[\\Qkb\\E]", "(?iu)\\B|[\\Qbk\\E]", "(?iu)\\B|[b-c]",
            "(?iu)\\B|[0-9]", "(?iU)\\B|[k]", "(?iU)\\B|[i]", "\\B|\\p{Zs}",
            "\\x{1F600}|\\B", "\\x{1F600}?\\B", "\\x{1F600}*\\B", "\\x{1F600}{0}\\B", "\\x{1F600}+|\\B", "\\x{1F600}{1,2}|\\B", "1\\x{1F600}?|\\B",
            "\\x{1F600}1?|\\B", "\\uD83D\\uDE00|\\B", "\\uD83D\\uDE00?\\B", "1\\uD83D\\uDE00?|\\B", "(?:\\x{1F600})1|\\B", "1(?:\\x{1F600})|\\B",
            "\\x{1F600}(?m)1|\\B", "1(?m)\\x{1F600}|\\B", "\\x{1F600}\\B|\\B", "\\x{1F600}\\Q1\\E?|\\B", "\\x{1F600}\\Q\\E?\\B",
            // The character itself counts everywhere, even in a comment.
            "\uD83D\uDE00|\\B", "\uD83D\uDE00?\\B", "\uD83D\uDE001|\\B", "1\uD83D\uDE00|\\B", "\\Q\uD83D\uDE001\\E|\\B", "\\Q1\uD83D\uDE00\\E|\\B",
            "\\\uD83D\uDE001|\\B", "1\\\uD83D\uDE00|\\B", "\\B|[\uD83D\uDE00]", "\\B|\\Q\uD83D\uDE00\\E", "\\B|\\Qbc\uD83D\uDE00de\\E",
            "(?x)\\B#\uD83D\uDE00", "(?x)\\B#b\uD83D\uDE00c\n", "(?x)\\B#\\Q\uD83D\uDE00\\E", "(?xd)\\B#\uD83D\uDE00",
        ],
    )
    fun javaSearchThatStepsOverSurrogatePairs(pattern: String) {
        assertSameSearchAsTheJdk(pattern, matchesInsideAPair = false)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "\\B", "(?iu)bc|\\B", "(?iu)bc\\B|\\B", "(?iu)b1|\\B", "(?iu)1b|\\B", "(?iu)1?\\B", "(?iu)1|\\B", "(?iu)-?\\B", "(?iu)-\\B|\\B",
            "(?iu)[b]?\\B", "(?iu)[b]|\\B", "(?i)b?\\B", "(?u)b?\\B", "(?iu)a\\Q\\Eb|\\B", "(?iu)\\Qbc\\E|\\B", "(?iu)\\Qbc1\\E?|\\B",
            "(?iu)a\\Qb1\\E?|\\B", "(?iu)bc1?|\\B", "(?iu)(?:bc)?\\B", "(?iu)\\u00df?\\B", "(?U)b?\\B", "(?iU-u)b?\\B", "(?iU)bc|\\B",
            "(?iu)\\B|[\\u0138]", "(?iu)\\B|[\\u00DF]", "(?iu)\\B|[bc]", "(?iu)\\B|[b1]", "(?iu)\\B|[b&&c]", "(?iu)\\B|[\\Qbc\\E]",
            "(?iU)\\B|[b]", "(?i)\\B|[k]", "(?u)\\B|[k]", "(?x)\\B#comment\n", "\\B|\\p{L1}", "\\B|\\p{ASCII}",
            // The JDK reads two or more escaped characters in a row as one string of units.
            "\\x{1F600}1|\\B", "1\\x{1F600}|\\B", "\\uD83D\\uDE00b|\\B", "b\\uD83D\\uDE00|\\B", "\\x{1F600}\\x{1F601}|\\B",
            "\\x{1F600}\\Q1\\E|\\B", "\\Q1\\E\\x{1F600}|\\B", "\\x{1F600}\\Q\\E1|\\B", "1\\x{1F600}2?|\\B", "\\x{1F600}12?|\\B",
            "(?iu)\\x{10400}1|\\B", "(?x)\\x{1F600} 1|\\B", "(?:\\x{1F600}1)|\\B", "\\B|\\x{1F600}b",
        ],
    )
    fun javaSearchThatMatchesInsideASurrogatePair(pattern: String) {
        assertSameSearchAsTheJdk(pattern, matchesInsideAPair = true)
    }

    private companion object {
        private const val ROCKET: String = "\uD83D\uDE80"
        private val PRINTABLE: CharRange = ' '..'~'

        private fun valuesOfLength(pattern: String, length: Int, options: RegexOptions = JAVA_SUBSTRING): List<String> =
            Deregex.compile(pattern, options).withLength(length, length).values().toList()

        private fun assertSameSearchAsTheJdk(pattern: String, matchesInsideAPair: Boolean) {
            // No pattern here matches the rocket itself.
            assertThat(PatternOracle.matches(pattern, "a${ROCKET}a", MatchMode.SUBSTRING))
                .describedAs("java.util.regex searching a pair with %s", escaped(pattern))
                .isEqualTo(matchesInsideAPair)

            for (pair in listOf(ROCKET, "\uD835\uDC00", "\uD83D\uDE00")) {
                val generator = Deregex.compile(pattern, JAVA_SUBSTRING.over("a$pair")).withLength(4, 4)
                val values = generator.values().toList()
                val expected = BruteForceOracle.allStrings("a$pair", 4).filter { value ->
                    value.length == 4 && PatternOracle.matches(pattern, value, MatchMode.SUBSTRING)
                }

                assertThat(values.filter { value -> value.replace(pair, "a").all { ch -> ch == 'a' } }).containsExactlyInAnyOrderElementsOf(expected)
                values.forEach { value -> PatternOracle.assertMatches(pattern, value, MatchMode.SUBSTRING) }
                generator.generateNonMatchingOrNull()?.let { value -> PatternOracle.assertDoesNotMatch(pattern, value, MatchMode.SUBSTRING) }
            }
            Deregex.compile(pattern, JAVA_SUBSTRING).withLength(4, 4).generateNonMatchingOrNull()
                ?.let { value -> PatternOracle.assertDoesNotMatch(pattern, value, MatchMode.SUBSTRING) }
        }
    }
}
