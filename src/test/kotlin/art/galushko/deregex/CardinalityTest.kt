package art.galushko.deregex

import art.galushko.deregex.testsupport.AmbiguousPatterns
import art.galushko.deregex.testsupport.compile
import com.sun.management.ThreadMXBean
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.FieldSource
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.lang.management.ManagementFactory
import java.math.BigInteger

/** How many different strings a pattern generates. */
class CardinalityTest {
    @ParameterizedTest(name = "{0} has {1} strings")
    @CsvSource(
        delimiter = ' ',
        value = [
            "a* 10001",
            "a{1,131072} 10000",
            "a{131072} 0",
            "(a|a){10000} 1",
            "(a?){1,131072} 10001",
            "(){1,131072} 1",
            "^[a-z]{1,4}$ 475254",
            "[a-z]?[a-z]? 703",
            "(?:a|ab)(?:b|) 3",
        ],
    )
    fun countsStringsWithinTheMaximumOutputLength(pattern: String, count: Long) {
        assertThat(Deregex.compile(pattern).cardinality()).isEqualTo(exactly(count.toBigInteger()))
    }

    /** One pattern for each way of counting: a fixed length, a range of lengths, and several branches. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("countsAroundTheLargestExactOne")
    fun countsAreExactUpTo4096Bits(pattern: String, min: Int?, max: Int?, expected: Cardinality) {
        assertThat(Deregex.compile(pattern).withLength(min, max).cardinality()).isEqualTo(expected)
    }

    @Test
    fun longAlternativesAreCountedExactly() {
        assertThat(Deregex.compile("(?:[ab]{3500}|[cd]{3500}|[ef]{3500})").cardinality())
            .isEqualTo(exactly(BigInteger.valueOf(3L).shiftLeft(3_500)))
        assertThat(Deregex.compile("(?:[ab]{4100}|[cd]{4100}|[ef]{4100})").cardinality()).isEqualTo(MORE_THAN_4096_BITS)
    }

    /** Two repeats of the same class next to each other have many live states at each length. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(
        strings = [
            "id:(a|a-b|a-c|a-d-e|a-d-f):[0-9]{12}:(x|x/y)/[\\w+=,.@\\-/]{1,1000}",
            "(^id:[a-z\\d-]+:x:[a-z\\d-]+:\\d{12}:p/[a-zA-Z0-9_.\\-]{1,255}/v/[a-zA-Z0-9_.\\-]{1,255}/[0-9]+$)",
            "^id:[a-z]{2}-[a-z]+-[0-9]:[0-9]{12}:s:[A-Za-z0-9/_+=.@-]{1,512}-[A-Za-z0-9]{6}$",
            "^id(?:-[a-z]+)*:[a-z0-9-]+:[a-z0-9-]*:[0-9]{0,12}:[a-zA-Z0-9:/_+=,.@-]{1,256}$",
        ],
    )
    fun longBoundedRepeatsAreCountedQuickly(pattern: String) {
        assertThat(Deregex.compile(pattern).withLength(20, 2_048).cardinality()).isEqualTo(MORE_THAN_4096_BITS)
    }

    /**
     * Their deterministic automata are huge, but each string has only one way through the pattern, so it is not needed.
     */
    @Test
    fun unambiguousPatternsAreCountedWithFewStates() {
        val options = RegexOptions.builder().charUniverse(CharUniverse.ofChars("ab")).maxOutputLength(64).build()
        val generator = Deregex.compile("(?:[ab]*a[ab]{25}|[ab]*b[ab]{25})", options)

        // Every string of 26 to 64 characters: 2^26 + ... + 2^64.
        assertThat(generator.minLength to generator.maxLength).isEqualTo(26 to 64)
        assertThat(generator.cardinality()).isEqualTo(exactly(BigInteger.ONE.shiftLeft(65) - BigInteger.ONE.shiftLeft(26)))
        assertThat(Deregex.compile("[a-z]*a[a-z]{20}").withLength(21, 22).cardinality())
            .isEqualTo(exactly(BigInteger.valueOf(26L).pow(20) + BigInteger.valueOf(26L).pow(21)))
    }

    @ParameterizedTest(name = "{1} {0}")
    @CsvSource("${AmbiguousPatterns.HUGE}, FULL, 1", "[ab]*a[ab]{20}, SUBSTRING, 21")
    fun countOverTheStateLimitIsUnknown(pattern: String, matchMode: MatchMode, minLength: Int) {
        val generator = compile(pattern) { matchMode(matchMode).maxStates(64) }

        assertThat(generator.cardinality()).isEqualTo(Cardinality.Unknown(CardinalityUnknownReason.STATE_LIMIT_EXCEEDED))
        assertThat(generator.minLength).isEqualTo(minLength)
        assertThat(generator.generate()).isEqualTo("a".repeat(minLength))
    }

    @Test
    fun lengthsWithoutValuesAreCountedEvenOverTheStateLimit() {
        val generator = compile(AmbiguousPatterns.HUGE) { maxStates(64) }

        assertThat(generator.withLength(0, 0).cardinality()).isEqualTo(exactly(BigInteger.ZERO))
    }

    @Test
    fun countThatNeedsTooMuchWorkIsUnknown() {
        val thirtyRuns = (('a'..'z') + ('A'..'D')).joinToString("") { ch -> "$ch+" }
        val generator = compile(thirtyRuns) { maxStates(1).maxOutputLength(40_000) }

        assertThat(generator.minLength to generator.maxLength).isEqualTo(30 to 40_000)
        assertThat(generator.cardinality()).isEqualTo(Cardinality.Unknown(CardinalityUnknownReason.WORK_LIMIT_EXCEEDED))
        // Up to 5 characters more than the 30 that are needed: C(35, 30) ways to spread them over the runs.
        assertThat(generator.withLength(30, 35).cardinality()).isEqualTo(exactly(BigInteger.valueOf(324_632L)))
    }

    /** With hundreds of digits, a step takes longer than elsewhere. Without extra charges, these patterns need 7 GB or more. */
    @ParameterizedTest
    @FieldSource("PATTERNS_WITH_LARGE_COUNTS")
    fun largeNumbersUseUpTheWorkLimitSooner(pattern: String) {
        val threads = ManagementFactory.getThreadMXBean() as ThreadMXBean
        val generator = Deregex.compile(pattern)

        val before = threads.currentThreadAllocatedBytes
        assertThat(generator.cardinality()).isEqualTo(Cardinality.Unknown(CardinalityUnknownReason.WORK_LIMIT_EXCEEDED))

        assertThat(threads.currentThreadAllocatedBytes - before).isLessThan(3_000_000_000L)
    }

    /** Each view keeps its own count, so that none of them returns the count of another. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["^[a-z]{1,4}$", "a|[ab]{2}|[ab]{4100}", "${AmbiguousPatterns.HUGE}|c"])
    fun countIsComputedOnce(pattern: String) {
        val generator = compile(pattern) { maxStates(64) }
        val views = listOf(generator, generator.withLength(0, 0))

        val counts = views.map(Deregex::cardinality)

        assertThat(counts).doesNotHaveDuplicates()
        assertThat(views.indices).allSatisfy { i -> assertThat(views[i].cardinality()).isSameAs(counts[i]) }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("exactCounts")
    fun exactCountGivesItsValue(count: BigInteger, int: Int?, long: Long?) {
        val cardinality = exactly(count)

        assertThat(cardinality.isExact).isTrue()
        assertThat(cardinality.isEmpty).isEqualTo(count.signum() == 0)
        assertThat(cardinality.exactOrNull()).isEqualTo(count)
        assertThat(cardinality.exactIntOrNull()).isEqualTo(int)
        assertThat(cardinality.exactLongOrNull()).isEqualTo(long)
        assertThat(cardinality.saturatedIntOrNull()).isEqualTo(int ?: Int.MAX_VALUE)
        assertThat(cardinality.saturatedLongOrNull()).isEqualTo(long ?: Long.MAX_VALUE)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("countsWithoutValue")
    fun hugeOrUnknownCountHasNoExactValue(cardinality: Cardinality, saturatedInt: Int?, saturatedLong: Long?) {
        assertThat(cardinality.isEmpty).isFalse()
        assertThat(cardinality.isExact).isFalse()
        assertThat(cardinality.exactOrNull()).isNull()
        assertThat(cardinality.exactIntOrNull()).isNull()
        assertThat(cardinality.exactLongOrNull()).isNull()
        assertThat(cardinality.saturatedIntOrNull()).isEqualTo(saturatedInt)
        assertThat(cardinality.saturatedLongOrNull()).isEqualTo(saturatedLong)
    }

    /** The first attempt counts all lengths together and gives up at the end. It must not use up the memory of the second one. */
    @Test
    fun lengthBoundsDoNotReduceTheMemoryForCounting() {
        val ends = (0x0200 until 0x023C).joinToString("|") { end -> "${end.toChar()}y" }
        val branches = (0x0100 until 0x0164).joinToString("|") { branch -> "${branch.toChar()}(?:$ends)x?" }
        val generator = compile("[a-z]{800}(?:$branches)") { maxPatternLength(100_000).maxOutputLength(2_000).maxStates(65_536) }
        val expected = BigInteger.valueOf(26L).pow(800).multiply(BigInteger.valueOf(6_000L))

        assertThat(generator.cardinality()).isEqualTo(exactly(expected.shiftLeft(1)))
        assertThat(generator.withLength(803, 803).cardinality()).isEqualTo(exactly(expected))
        assertThat(generator.withLength(804, 804).cardinality()).isEqualTo(exactly(expected))
    }

    @Test
    fun resultsAreValues() {
        val results = listOf(
            exactly(BigInteger.ONE), exactly(BigInteger.TWO), Cardinality.ExceedsLimit(65), Cardinality.ExceedsLimit(66),
            Cardinality.Unknown(CardinalityUnknownReason.STATE_LIMIT_EXCEEDED), Cardinality.Unknown(CardinalityUnknownReason.WORK_LIMIT_EXCEEDED),
        )

        assertThat(results).doesNotHaveDuplicates()
        assertThat(exactly(BigInteger.ONE)).isEqualTo(results[0]).hasSameHashCodeAs(results[0]).hasToString("Exact(count=1)")
        assertThat(Cardinality.ExceedsLimit(65)).isEqualTo(results[2]).hasSameHashCodeAs(results[2]).hasToString("ExceedsLimit(minBitLength=65)")
        assertThat(Cardinality.Unknown(CardinalityUnknownReason.STATE_LIMIT_EXCEEDED))
            .isEqualTo(results[4]).hasSameHashCodeAs(results[4]).hasToString("Unknown(reason=STATE_LIMIT_EXCEEDED)")
    }

    @Test
    fun invalidCountsAreRejected() {
        assertThatThrownBy { exactly(BigInteger.valueOf(-1L)) }
            .isExactlyInstanceOf(IllegalArgumentException::class.java)
            .hasMessage("count must not be negative, was -1")
        // Up to 64 bits the count could still fit a Long, which `saturatedLongOrNull` would then get wrong.
        for (bits in listOf(0, 2, 64)) {
            assertThatThrownBy { Cardinality.ExceedsLimit(bits) }
                .isExactlyInstanceOf(IllegalArgumentException::class.java)
                .hasMessage("minBitLength must be greater than 64, was $bits")
        }
    }

    private companion object {
        @JvmField
        val PATTERNS_WITH_LARGE_COUNTS: List<String> = listOf(
            "[ab]*a[ab]{9}c(?:[a-z]{1,30}[0-9]){1,200}",
            // The counts are just below 2^4096 when they are multiplied by the 17 characters that start each alternative.
            (0 until 35).joinToString("|", prefix = "[ab]{4095}c+d{0,250}(?:", postfix = ")z{1400}") { i ->
                "[\\x{%X}-\\x{%X}]\\x{%X}".format(0x300 + 17 * i, 0x310 + 17 * i, 0x2000 + i)
            },
        )

        val MORE_THAN_4096_BITS: Cardinality = Cardinality.ExceedsLimit(4_097)

        fun exactly(count: BigInteger): Cardinality = Cardinality.Exact(count)

        @JvmStatic
        fun countsAroundTheLargestExactOne(): List<Arguments> {
            val largest = BigInteger.ONE.shiftLeft(4_096) - BigInteger.ONE
            return listOf(
                arguments("[ab]{4095}", null, null, exactly(BigInteger.ONE.shiftLeft(4_095))),
                arguments("[ab]{4096}", null, null, MORE_THAN_4096_BITS),
                arguments("(?!b{4096}$)[ab]{4096}", null, null, exactly(largest)),
                arguments("[ab]{0,4095}", null, null, exactly(largest)),
                arguments("[ab]{0,4095}|c", null, null, MORE_THAN_4096_BITS),
                arguments("[ab]*", 0, 4_095, exactly(largest)),
                arguments("[ab]*", 0, 4_096, MORE_THAN_4096_BITS),
                arguments("a|b[ab]{4096}", 1, 4_096, exactly(BigInteger.ONE)),
                arguments("a|b[ab]{4096}", 1, 4_097, MORE_THAN_4096_BITS),
            )
        }

        @JvmStatic
        fun exactCounts(): List<Arguments> {
            val intMax = Int.MAX_VALUE.toLong()
            return listOf(
                arguments(BigInteger.ZERO, 0, 0L),
                arguments(intMax.toBigInteger(), Int.MAX_VALUE, intMax),
                arguments((intMax + 1L).toBigInteger(), null, intMax + 1L),
                arguments(Long.MAX_VALUE.toBigInteger(), null, Long.MAX_VALUE),
                arguments(Long.MAX_VALUE.toBigInteger() + BigInteger.ONE, null, null),
                arguments(BigInteger.ONE.shiftLeft(4_095), null, null),
            )
        }

        @JvmStatic
        fun countsWithoutValue(): List<Arguments> = listOf(
            arguments(Cardinality.ExceedsLimit(65), Int.MAX_VALUE, Long.MAX_VALUE),
            arguments(MORE_THAN_4096_BITS, Int.MAX_VALUE, Long.MAX_VALUE),
            arguments(Cardinality.Unknown(CardinalityUnknownReason.STATE_LIMIT_EXCEEDED), null, null),
            arguments(Cardinality.Unknown(CardinalityUnknownReason.WORK_LIMIT_EXCEEDED), null, null),
        )
    }
}
