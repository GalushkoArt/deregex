package art.galushko.deregex.limits

import art.galushko.deregex.Cardinality
import art.galushko.deregex.CharOrdering
import art.galushko.deregex.Deregex
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.SelectionMode
import art.galushko.deregex.testsupport.CompileOutcomes.describe
import art.galushko.deregex.testsupport.CompileOutcomes.outcomeOf
import art.galushko.deregex.testsupport.TestThreads
import art.galushko.deregex.testsupport.assertEndsSoon
import art.galushko.deregex.testsupport.compile
import art.galushko.deregex.testsupport.consecutiveCharacters
import art.galushko.deregex.testsupport.isolatedCharacters
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigInteger
import java.util.regex.Pattern

/** Long patterns and long values take time in proportion to their length, and no recursion over that length. */
class LongPatternTest {
    @ParameterizedTest(name = "{0}")
    @MethodSource("longPatterns")
    fun longPatternsWorkOnASmallStack(description: String, pattern: String, values: Map<Long, String>, count: Cardinality) {
        TestThreads.onSmallStack {
            val generator = Deregex.compile(pattern)

            assertThat(values.keys.associateWith(generator::generateAt)).describedAs(description).isEqualTo(values)
            assertThat(generator.cardinality()).isEqualTo(count)
        }
    }

    /** Lengths above the default maximum, up to the longest one that an automaton can have. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(ints = [15_000, 131_071])
    fun longFixedLengthsAreGenerated(length: Int) {
        val generator = compile("[ab]{$length}") { maxOutputLength(length) }

        assertThat(generator.minLength to generator.maxLength).isEqualTo(length to length)
        assertThat(generator.generate()).isEqualTo("a".repeat(length))
        assertThat(generator.generateAt(1L)).isEqualTo("a".repeat(length - 1) + "b")
    }

    @Test
    fun valuesOfEveryLengthAreGeneratedQuickly() {
        val outcome = assertEndsSoon {
            val values = Deregex.compile("a*").withLength(0, 3_000).values().toList()
            if (values == List(3_001) { length -> "a".repeat(length) }) "expected values" else "unexpected values"
        }

        assertThat(outcome).isEqualTo("expected values")
    }

    /** The smallest work limit leaves ten steps for each character, so work that grows faster than the length does not fit. */
    @Test
    fun longValueTakesStepsInProportionToItsLength() {
        val generator = compile("a*") { maxStates(1).maxOutputLength(100_000) }

        assertThat(generator.withLength(100_000, 100_000).values().single()).isEqualTo("a".repeat(100_000))
    }

    @Test
    fun unboundedPrefixBeforeALongTailIsFast() {
        val outcome = assertEndsSoon {
            val generator = Deregex.compile("[a-z]+[a-z]{500}")
            "${generator.minLength}..${generator.maxLength}, ${generator.cardinality()}, ${generator.generate() == "a".repeat(501)}"
        }

        assertThat(outcome).isEqualTo("501..10000, ${Cardinality.ExceedsLimit(4_097)}, true")
    }

    @Test
    fun repeatedPairsBeforeALongTailAreCounted() {
        val generator = Deregex.compile("(?:ab)+[0-9]{500}")

        assertThat(generator.minLength to generator.maxLength).isEqualTo(502 to 10_000)
        assertThat(generator.withLength(504, 504).generate()).isEqualTo("abab" + "0".repeat(500))
        assertThat(generator.withLength(10_000, 10_000).generate()).isEqualTo("ab".repeat(4_750) + "0".repeat(500))
        assertThat(listOf(503, 9_999).map { length -> generator.withLength(length, length).generateOrNull() }).containsOnlyNulls()
        assertThat(generator.cardinality()).isEqualTo(Cardinality.Exact(BigInteger.valueOf(4_750L) * BigInteger.TEN.pow(500)))
    }

    /** Strings of 8,000 characters either finish or stop at the work limit. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("manyAlternatives")
    fun manyAlternativesPerPositionAreFast(description: String, pattern: String, padding: String, ends: List<String>, fitsWorkLimit: Boolean) {
        val options = RegexOptions.builder().charOrdering(CharOrdering.CODE_POINT).build()
        val generator = Deregex.compile(pattern, options)
        val shortView = generator.withLength(200, 200)
        val longView = generator.withLength(8_000, 8_000)

        assertThat(ends.indices.map { index -> shortView.generateAt(index.toLong()) })
            .describedAs(description)
            .isEqualTo(ends.map { end -> padding.repeat(200 - end.length) + end })
        val longValue = padding.repeat(8_000 - ends.first().length) + ends.first()
        assertThat(assertEndsSoon { describe { longView.generate() } }).isEqualTo(if (fitsWorkLimit) longValue else WORK_LIMIT)
    }

    @Test
    fun randomChoiceAmongManyAlternativesIsFast() {
        val pattern = "\uFF5E*(?:${alternatives(1_800)})?"
        val generator = compile(pattern) { selection(SelectionMode.Random(42L)) }

        val value = generator.withLength(200, 200).generate()

        assertThat(value).hasSize(200).matches(pattern)
        assertThat(assertEndsSoon { describe { generator.withLength(8_000, 8_000).generate() } }).isEqualTo(WORK_LIMIT)
    }

    @Test
    fun longSubstringPatternsAreFast() {
        val options = RegexOptions.ecma262Builder().maxPatternLength(100_000).build()

        val outcome = assertEndsSoon {
            val generator = Deregex.compile("a?".repeat(50_000), options)
            "${generator.minLength} ${generator.withLength(1, 1).generate()}"
        }

        assertThat(outcome).isEqualTo("0 a")
    }

    @Test
    fun nestedOptionalAnchorsWorkOnASmallStack() {
        val pattern = "(?:^|a".repeat(128) + "a" + ")?".repeat(128)

        val (match, nonMatch) = TestThreads.onSmallStack {
            val generator = Deregex.compile(pattern)
            generator.generate() to generator.generateNonMatching()
        }

        assertThat(Pattern.matches(pattern, match)).isTrue()
        assertThat(Pattern.matches(pattern, nonMatch)).isFalse()
    }

    @Test
    fun nestedRepeatsOfWideClassesAreFast() {
        val pattern = "(?:".repeat(120) + List(3_900) { "\\sa" }.joinToString("|") + ")+".repeat(120)
        val options = RegexOptions.builder().customSpaceChars(isolatedCharacters(16_000, first = 0x10000)).build()

        assertThat(assertEndsSoon { outcomeOf(pattern, options) }).isEqualTo("RegexLimitExceededException nfaTransitions 524288")
    }

    private companion object {
        const val WORK_LIMIT: String = "RegexLimitExceededException workSteps 16777216"

        @JvmStatic
        fun longPatterns(): List<Arguments> {
            val one = Cardinality.Exact(BigInteger.ONE)
            val letters = "abcdefghij".repeat(1_000)
            val branches = consecutiveCharacters(5_000, '\u4e00')
            return listOf(
                arguments("fixed repeat", "a{10000}", mapOf(0L to "a".repeat(10_000)), one),
                arguments(
                    "bounded repeat",
                    "a{1,10000}",
                    mapOf(0L to "a", 9_999L to "a".repeat(10_000)),
                    Cardinality.Exact(BigInteger.valueOf(10_000L)),
                ),
                arguments(
                    "repeated class",
                    "[a-z]{10000}",
                    mapOf(0L to "a".repeat(10_000), 25L to "a".repeat(9_999) + "z"),
                    Cardinality.ExceedsLimit(4_097),
                ),
                arguments("literal", letters, mapOf(0L to letters), one),
                arguments("groups", "(a)".repeat(5_000), mapOf(0L to "a".repeat(5_000)), one),
                arguments(
                    "branches",
                    branches.toList().joinToString("|") { ch -> "$ch" },
                    mapOf(0L to "\u4e00", 4_999L to "${branches.last()}"),
                    Cardinality.Exact(BigInteger.valueOf(5_000L)),
                ),
            )
        }

        /** The full-width tilde sorts after every other character here, so the first values end in the first alternatives. */
        @JvmStatic
        fun manyAlternatives(): List<Arguments> {
            val tilde = "\uFF5E"
            val bracket = "\uFF5D"
            val repeats = consecutiveCharacters(16, '\u0500').toList().joinToString("|") { ch -> "$tilde*$ch?" }
            return listOf(
                arguments("after one repeat", "$tilde*(?:${alternatives(1_800)})?", tilde, listOf("\u0100!", "\u0101!"), false),
                arguments("after 16 repeats", "(?:$repeats)(?:${alternatives(1_000)})?", tilde, listOf("\u0500\u0100!"), false),
                arguments(
                    "after an ambiguous repeat",
                    "[$tilde$bracket]*$tilde[$tilde$bracket]{14}(?:${alternatives(1_000)})?",
                    bracket,
                    listOf(tilde + bracket.repeat(14)),
                    true,
                ),
            )
        }

        fun alternatives(count: Int): String = consecutiveCharacters(count, '\u0100').toList().joinToString("|") { ch -> "$ch!" }
    }
}
