package art.galushko.deregex

import art.galushko.deregex.testsupport.ECMA_FULL
import art.galushko.deregex.testsupport.JAVA_SUBSTRING
import art.galushko.deregex.testsupport.assertEndsSoon
import art.galushko.deregex.testsupport.assertLimitExceeded
import art.galushko.deregex.testsupport.compile
import art.galushko.deregex.testsupport.isolatedCharacters
import art.galushko.deregex.testsupport.over
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.FieldSource
import org.junit.jupiter.params.provider.ValueSource
import java.util.regex.Pattern

/** Strings that a pattern does not match. */
class NonMatchingTest {
    @ParameterizedTest(name = "{0}")
    @FieldSource("KNOWN_NON_MATCHES")
    fun knownNonMatchIsGenerated(case: NonMatch) {
        val view = case.view()

        assertThat(view.generateNonMatchingOrNull()).isEqualTo(case.expected)
        assertThat(view.generateNonMatching()).isEqualTo(case.expected)
    }

    @ParameterizedTest(name = "{0}")
    @FieldSource("UNIVERSAL_PATTERNS")
    fun patternThatMatchesEverythingHasNoNonMatch(case: NonMatch) {
        val view = case.view()

        assertThat(view.generateNonMatchingOrNull()).isNull()
        assertThatThrownBy { view.generateNonMatching() }
            .isInstanceOf(UnsatisfiablePatternException::class.java)
            .hasMessageEndingWith("every string with a length in ${case.min ?: 0}..${case.max ?: 10_000} matches")
    }

    /**
     * Lengths that the pattern has values of come first, then all others, and the empty string comes last. Within them
     * the shortest string wins, and then the first one in the order of values.
     */
    @ParameterizedTest(name = "{0}")
    @ValueSource(
        strings = [
            "a", "ab|b", "[ab]", "[ab]{2}", "a*", "[a-c]{2,3}", "(?:a|bb)+", "[ab]*a[ab]?", "a?b?", "[^a]*", "(?=.*a)[ab]{2,4}",
            "[\\s\\S]", "[\\s\\S]*", "[\\s\\S]+", "[\\s\\S]{0,2}", "|[ab][\\s\\S]*", "(?!ab)[\\s\\S]*",
        ],
    )
    fun nonMatchIsTheFirstStringThatDoesNotMatch(pattern: String) {
        val compiled = Pattern.compile(pattern)
        val matches = { value: String -> compiled.matcher(value).matches() }
        val generator = compile(pattern) { maxOutputLength(4) }

        assertThat((0..4).flatMap { min -> (min..4).map { max -> min..max } }).allSatisfy { lengths ->
            val (own, others) = STRINGS_UP_TO_4.filter { value -> value.length in lengths }.partition(matches)
            val ownLengths = own.minOfOrNull(String::length)?.rangeTo(own.maxOf(String::length)) ?: IntRange.EMPTY
            val expected = others.minWithOrNull(
                compareBy({ value -> value.isEmpty() }, { value -> value.length !in ownLengths }, { value -> value.length }, { value -> value }),
            )

            assertThat(generator.withLength(lengths.first, lengths.last).generateNonMatchingOrNull()).isEqualTo(expected)
        }
    }

    /** Two UTF-16 units can be one character, which `[\s\S]{2}` does not match. */
    @Test
    fun supplementaryCharacterCanBeTheOnlyNonMatch() {
        assertThat(Deregex.compile("^[\\s\\S]{2}$").withLength(2, 2).generateNonMatching()).isEqualTo("\uD800\uDC00")
        assertThat(Pattern.matches("^[\\s\\S]{2}$", "\uD800\uDC00")).isFalse()
    }

    /** The universe limits values only. A string that does not match may have any character. */
    @Test
    fun nonMatchMayLeaveTheUniverse() {
        val options = RegexOptions.DEFAULT.over("abc")

        assertThat(Deregex.compile(".", options).generateNonMatching()).isEqualTo("\n")
        assertThat(Deregex.compile("[a-z]", options).generateNonMatching()).isEqualTo("A")
        assertThat(Deregex.compile("[\\x{10000}\\x00-\\uFFFF]", options).withLength(2, 2).generateNonMatching()).isEqualTo("aa")
    }

    @Test
    fun customSpaceCharactersDecideTheNonMatch() {
        val options = RegexOptions.builder().customSpaceChars(" ").build()

        assertThat(Deregex.compile("\\S+", options).generateNonMatching()).isEqualTo(" ")
        assertThat(Deregex.compile("(?:\\S|\\t)+", options).generateNonMatching()).isEqualTo(" ")
        assertThat(Deregex.compile("(?:\\s|[\\x21-\\uFFFF])+", options).generateNonMatching()).isEqualTo("\n")
    }

    @ParameterizedTest(name = "{0}")
    @FieldSource("LONG_NON_MATCHES")
    fun longBoundedPatternsHaveALongerNonMatch(case: NonMatch) {
        assertThat(case.view().generateNonMatching()).isEqualTo(case.expected)
    }

    @Test
    fun failedSearchIsNotReportedAsNoResult() {
        val generator = compile(MANY_STATES) { maxStates(16) }

        assertLimitExceeded("states", 16L) { generator.generateNonMatchingOrNull() }
        assertLimitExceeded("states", 16L) { generator.generateNonMatching() }
        assertThat(Pattern.matches(MANY_STATES, "b")).isFalse()
    }

    @Test
    fun failedSearchFailsTheSameWayAgain() {
        val generator = compile(MANY_STATES) { maxStates(16) }

        repeat(50) { assertLimitExceeded("states", 16L) { generator.generateNonMatchingOrNull() } }
        assertThat(generator.generate()).isEqualTo("a")
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["(?:a|\\x{1F600}b)*b?", "[ab]*a[ab]{2}", "(?:a|ab|b)*\\x{1F600}"])
    fun nonMatchDoesNotChangeTheValues(pattern: String) {
        val options = RegexOptions.DEFAULT.over("ab\uD83D\uDE00").toBuilder().maxOutputLength(6).build()
        val fresh = Deregex.compile(pattern, options)
        val used = Deregex.compile(pattern, options)

        val nonMatch = used.generateNonMatching()

        assertThat(Pattern.matches(pattern, nonMatch)).isFalse()
        assertThat(used.cardinality()).isEqualTo(fresh.cardinality())
        assertThat(used.values().toList()).isEqualTo(fresh.values().toList())
        assertThat(used.generateNonMatching()).isEqualTo(nonMatch)
    }

    @Test
    fun nonMatchOverManySeparateRangesIsFast() {
        val options = RegexOptions.ecma262Builder().maxOutputLength(131_070).customSpaceChars(isolatedCharacters(24_000, first = 0x0100)).build()

        val outcome = assertEndsSoon {
            val nonMatch = Deregex.compile("[^\\uF000]|\\s\\s", options).withLength(100_000, 100_000).generateNonMatching()
            if (nonMatch == "\uF000".repeat(100_000)) "expected string" else "unexpected string"
        }

        assertThat(outcome).isEqualTo("expected string")
    }

    /** What [pattern] does not match with [options] and a length from [min] to [max]. */
    class NonMatch(
        private val pattern: String,
        val expected: String? = null,
        private val options: RegexOptions = RegexOptions.DEFAULT,
        val min: Int? = null,
        val max: Int? = null,
    ) {
        fun view(): Deregex = Deregex.compile(pattern, options).withLength(min, max)

        override fun toString(): String = "$pattern, ${options.dialect} ${options.matchMode}, ${min ?: 0}..${max ?: "end"}"
    }

    private companion object {
        /** Two alternatives whose complement needs more states than any limit allows. */
        const val MANY_STATES: String = "^(?:[ab]*a[ab]{18}|a[ab]*)$"
        const val SUPPLEMENTARY: String = "\uD800\uDC00"

        /** `c` stands for every character that the patterns do not mention, because it is the first of them. */
        val STRINGS_UP_TO_4: List<String> = (1..4).runningFold(listOf("")) { shorter, _ ->
            shorter.flatMap { value -> listOf("a", "b", "c", "d").map { ch -> value + ch } }
        }.flatten()

        @JvmField
        val KNOWN_NON_MATCHES: List<NonMatch> = listOf(
            NonMatch("^[A-Z]{3}$", "aaa"),
            NonMatch("a", "aaa", min = 3, max = 4),
            NonMatch("^[ -~]*$", "\u00E0"),
            NonMatch("^.*$", "\n"),
            NonMatch("^.*$", "\na", JAVA_SUBSTRING),
            NonMatch("^.*$", "\n", ECMA_FULL),
            NonMatch("^.*$", "\n", RegexOptions.ECMA_262),
            NonMatch("^.{1,3}$", "\n", min = 0, max = 3),
            NonMatch("^.{1,3}$", "\n", JAVA_SUBSTRING, min = 0, max = 3),
            NonMatch("^.{1,3}$", "\n", ECMA_FULL, min = 0, max = 3),
            NonMatch("^.{1,3}$", "\n", RegexOptions.ECMA_262, min = 0, max = 3),
            NonMatch("^.{0,3}$", "\na", JAVA_SUBSTRING, min = 0, max = 3),
            NonMatch("^[\\s\\S]{1,3}$", "aaaa"),
            NonMatch("^[\\s\\S]{1,3}$", "", min = 0, max = 3),
            NonMatch("^[\\s\\S]+$", ""),
        )

        @JvmField
        val UNIVERSAL_PATTERNS: List<NonMatch> = listOf(
            NonMatch("^[\\s\\S]*$"),
            NonMatch("(?s)^.*$"),
            NonMatch("^[\\s\\S]{1,3}$", min = 1, max = 3),
            NonMatch("a*", options = JAVA_SUBSTRING),
            NonMatch("(?s).{0,5000}", options = RegexOptions.ECMA_262),
            NonMatch("(?s).{1,5000}", options = RegexOptions.ECMA_262, min = 1, max = 100),
            NonMatch("a{0,5000}|b{2,5000}", options = RegexOptions.ECMA_262),
        )

        @JvmField
        val LONG_NON_MATCHES: List<NonMatch> = listOf(
            NonMatch("a{1000}", "a".repeat(999) + "b"),
            NonMatch("a{10000}", "a".repeat(9_999) + "b"),
            NonMatch("a{1,1000}", "b"),
            NonMatch("(?s).{1,5000}", "a".repeat(5_001)),
            NonMatch("(?s).{1,5000}", "", RegexOptions.ECMA_262),
            NonMatch("^[\\s\\S]{1,2048}$", "a".repeat(2_049), RegexOptions.ECMA_262),
            NonMatch("^[\\s\\S]{2000}$", "a".repeat(1_998) + SUPPLEMENTARY, RegexOptions.ECMA_262),
            NonMatch("^[\\s\\S]{2000}$", "a", RegexOptions.ECMA_262, min = 0, max = 1_999),
            NonMatch("^[\\s\\S]{2500}$", "a".repeat(2_498) + SUPPLEMENTARY, RegexOptions.ECMA_262),
            NonMatch("^[\\s\\S]{1500,3000}$", "a".repeat(1_498) + SUPPLEMENTARY, RegexOptions.ECMA_262),
            NonMatch("^[\\s\\S]{1500,3000}$", "a", RegexOptions.ECMA_262, min = 0, max = 1_499),
        )
    }
}
