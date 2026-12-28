package art.galushko.deregex

import art.galushko.deregex.testsupport.AmbiguousPatterns
import art.galushko.deregex.testsupport.assertGenerates
import art.galushko.deregex.testsupport.compile
import art.galushko.deregex.testsupport.over
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatExceptionOfType
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigInteger
import java.util.regex.Pattern

/** Values come shortest first, and in the order of their characters within one length. */
class ShortlexOrderTest {
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["(a|b){1,3}", "(b|a){1,3}", "[ab]{1,3}", "[ba]{1,3}", "(a|b|a){1,3}"])
    fun equivalentPatternsHaveTheSameOrder(pattern: String) {
        assertGenerates(pattern, "a", "b", "aa", "ab", "ba", "bb", "aaa", "aab", "aba", "abb", "baa", "bab", "bba", "bbb")
    }

    /**
     * Small limits make the library walk sets of states instead of building a deterministic automaton. The values, their
     * order, and their indexes have to stay the same.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("patternsOfEveryKind")
    fun orderDoesNotDependOnMaxStates(pattern: String) {
        val oracle = Pattern.compile(pattern)
        val expected = STRINGS_UP_TO_5.filter { value -> oracle.matcher(value).matches() }

        for (maxStates in listOf(1, 8, 16_384)) {
            val options = RegexOptions.DEFAULT.over(ALPHABET.joinToString("")).toBuilder().maxOutputLength(5).maxStates(maxStates).build()
            val generator = Deregex.compile(pattern, options)

            assertThat(generator.values().toList()).describedAs("maxStates = %d", maxStates).isEqualTo(expected)
            assertThat(expected.indices.map { index -> generator.generateAt(index.toLong()) }).isEqualTo(expected)
            assertThatExceptionOfType(IndexOutOfBoundsException::class.java).isThrownBy { generator.generateAt(expected.size.toLong()) }
        }
    }

    @Test
    fun valuesOverTheStateLimitHaveNoGapsAndNoRepeats() {
        val counted = compile(AmbiguousPatterns.SMALL)
        val walked = compile(AmbiguousPatterns.SMALL) { maxStates(8) }
        val oracle = Pattern.compile(AmbiguousPatterns.SMALL)
        // 64 strings of 7 characters start with `a`. Of the longer ones, those with an `a` seven places before the end count as well.
        val expected = (7..9).flatMap { length -> binaryStrings(length).filter { value -> oracle.matcher(value).matches() } }

        assertThat(expected).hasSize(640)
        assertThat(counted.cardinality()).isInstanceOf(Cardinality.ExceedsLimit::class.java)
        assertThat(walked.cardinality()).isEqualTo(Cardinality.Unknown(CardinalityUnknownReason.STATE_LIMIT_EXCEEDED))
        assertThat(counted.withLength(7, 9).values().toList()).isEqualTo(expected)
        assertThat(walked.withLength(7, 9).values().toList()).isEqualTo(expected)
    }

    @Test
    fun generateAtAgreesWithValuesFarIntoTheSequence() {
        val counted = compile(AmbiguousPatterns.SMALL)
        val walked = compile(AmbiguousPatterns.SMALL) { maxStates(8) }

        assertThat(walked.values().drop(100_000).first()).isEqualTo(counted.generateAt(100_000L))
        assertThat(walked.generateAt(10_000L)).isEqualTo(counted.generateAt(10_000L))
    }

    @ParameterizedTest(name = "maxStates = {0}")
    @ValueSource(ints = [8, 16_384])
    fun periodicLengthsAreOrdered(maxStates: Int) {
        val generator = compile("(?:a{7})*|(?:a{11})*|[ab]{2}b?") { maxOutputLength(200).maxStates(maxStates) }
        val periodic = (0..200).filter { length -> length % 7 == 0 || length % 11 == 0 }.map { length -> "a".repeat(length) }

        assertThat(generator.values().toList())
            .isEqualTo(listOf("", "aa", "ab", "ba", "bb", "aab", "abb", "bab", "bbb") + periodic.drop(1))
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("valuesAtTheLargestIndex")
    fun largestIndexIsReached(pattern: String, expected: String) {
        assertThat(Deregex.compile(pattern).generateAt(Long.MAX_VALUE)).isEqualTo(expected)
    }

    @Test
    fun largestIndexCanBeTheFirstOnePastTheEnd() {
        val generator = Deregex.compile("(?!b{63}$)[ab]{63}")

        assertThat(generator.cardinality()).isEqualTo(Cardinality.Exact(BigInteger.valueOf(Long.MAX_VALUE)))
        assertThat(generator.generateAt(Long.MAX_VALUE - 1L)).isEqualTo("b".repeat(62) + "a")
        for (tooSmall in listOf(generator, Deregex.compile("[ab]{62}"))) {
            assertThatExceptionOfType(IndexOutOfBoundsException::class.java).isThrownBy { tooSmall.generateAt(Long.MAX_VALUE) }
        }
    }

    private companion object {
        val ALPHABET: List<String> = listOf("a", "b", "c", "\uD83D\uDE00", "\uD83D\uDE01")

        /** All strings of up to five UTF-16 units over [ALPHABET], in the order that is expected of the library. */
        val STRINGS_UP_TO_5: List<String> = (1..5)
            .runningFold(listOf("")) { shorter, _ -> shorter.flatMap { value -> ALPHABET.map { ch -> value + ch } } }
            .flatten()
            .filter { value -> value.length <= 5 }
            // No character of the alphabet sorts differently as a pair of surrogates, so strings compare like their characters.
            .sortedWith(compareBy(String::length).thenComparing(Comparator.naturalOrder()))

        fun binaryStrings(length: Int): List<String> =
            (0 until (1 shl length)).map { bits -> String(CharArray(length) { i -> if (bits shr (length - 1 - i) and 1 == 0) 'a' else 'b' }) }

        /** The largest index is 2^63 - 1. */
        @JvmStatic
        fun valuesAtTheLargestIndex(): List<Arguments> = listOf(
            // The last of 2^63 strings, and the last one of the first half of 2^64.
            arguments("[ab]{63}", "b".repeat(63)),
            arguments("[ab]{64}", "a" + "b".repeat(63)),
            // 2^63 - 1 strings are shorter.
            arguments("[ab]{0,63}", "a".repeat(63)),
            arguments("[ab]{0,62}|[ab]{64}", "a".repeat(64)),
        )

        @JvmStatic
        fun patternsOfEveryKind(): List<String> = listOf(
            "",
            "|a|\\x{1F600}",
            "(?:a|ab|b)*",
            "(?:[ab]|\\x{1F600}[ac])*b?",
            "[ab]*a[ab\\x{1F601}]{2}",
            "(?:a\\x{1F600}|[^a]b)*",
            "(?:a{1,2}){1,3}\\x{1F601}?|c*",
            "[a-c\\x{1F600}\\x{1F601}]{0,3}",
            "(?:a[bc]){2}|b(?:c|\\x{1F600}){0,2}",
            "(?:[ab]*a[ab]{10}|a[ab]*|(?:\\x{1F600}|\\x{1F601})a?|)",
            ".\\b.",
        )
    }
}
