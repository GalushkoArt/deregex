package art.galushko.deregex.limits

import art.galushko.deregex.Cardinality
import art.galushko.deregex.Deregex
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.SelectionMode
import art.galushko.deregex.testsupport.CompileOutcomes.describe
import art.galushko.deregex.testsupport.CompileOutcomes.outcomeOf
import art.galushko.deregex.testsupport.ECMA_FULL
import art.galushko.deregex.testsupport.TestThreads
import art.galushko.deregex.testsupport.assertEndsSoon
import art.galushko.deregex.testsupport.assertLimitExceeded
import art.galushko.deregex.testsupport.isolatedCharacters
import art.galushko.deregex.testsupport.over
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.function.ThrowingSupplier
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigInteger
import java.time.Duration
import java.util.regex.Pattern

/** Every resource limit is reported by its name and value, and a pattern that stays below the limit works. */
class ResourceLimitTest {
    @ParameterizedTest(name = "{0}")
    @MethodSource("art.galushko.deregex.limits.LimitCases#all")
    fun limitIsReported(case: LimitCase) {
        assertThat(case.use(case.fits)).isNotNull()
        assertLimitExceeded(case.limitName, case.limit) { case.use(case.exceeds) }
    }

    @Test
    fun patternLengthIsCheckedBeforeSyntax() {
        val options = RegexOptions.builder().maxPatternLength(32).build()

        assertLimitExceeded("patternLength", 32L) { Deregex.compile("[unclosed" + "a".repeat(30), options) }
        assertLimitExceeded("patternLength", 32L) { Deregex.compile("\\X" + "a".repeat(31), options) }
    }

    @ParameterizedTest(name = "maxStates = {0}")
    @CsvSource("1, 1000000", "976, 1000000", "977, 1000448", "16384, 16777216", "32768, 33554432", "1000000, 64000000")
    fun workLimitGrowsWithMaxStates(maxStates: Int, workSteps: Long) {
        val options = RegexOptions.builder().maxStates(maxStates).build()

        assertLimitExceeded("workSteps", workSteps) { Deregex.compile("(?:$AMBIGUOUS){2}", options).generateAt(Long.MAX_VALUE) }
    }

    @ParameterizedTest(name = "maxStates = {0}, maxOutputLength = {1}")
    @CsvSource("16384, 10000, 32768", "50000, 10000, 50000", "16384, 65536, 65538", "16384, 200000, 131072", "1000000, 10000, 131072")
    fun automatonLimitGrowsWithTheOptions(maxStates: Int, maxOutputLength: Int, nfaStates: Long) {
        val options = RegexOptions.builder().maxStates(maxStates).maxOutputLength(maxOutputLength).build()
        val pattern = ('a'..'t').joinToString("|") { ch -> "$ch{9000}" }

        assertLimitExceeded("nfaStates", nfaStates) { Deregex.compile(pattern, options) }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("art.galushko.deregex.limits.LimitCases#deepNesting")
    fun deepNestingFailsAtOnceOnASmallStack(nesting: DeepNesting) {
        val options = (if (nesting.ecma) ECMA_FULL else RegexOptions.DEFAULT).toBuilder().maxPatternLength(LONGEST_PATTERN).build()

        assertThat(TestThreads.onSmallStack { assertEndsSoon { outcomeOf(nesting.pattern, options) } })
            .isEqualTo("RegexLimitExceededException astDepth 128")
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("art.galushko.deregex.limits.LimitCases#hugeIndexes")
    fun hugeIndexFailsQuickly(case: HugeIndex) {
        val generator = Deregex.compile(case.pattern, case.options)

        assertThat(assertEndsSoon { describe { generator.generateAt(case.index) } })
            .isEqualTo("RegexLimitExceededException workSteps ${case.workSteps}")
        // Iteration has a budget for each value, so the first values are still there.
        assertThat(generator.values().take(20).toList()).doesNotHaveDuplicates().hasSize(20)
            .isEqualTo((0L until 20L).map(generator::generateAt))
            .allMatch { value -> Pattern.matches(case.pattern, value) }
    }

    @Test
    fun randomSelectionReportsTheWorkLimit() {
        val options = RegexOptions.DEFAULT.over("ab").toBuilder().maxStates(1).maxOutputLength(100_000).selection(SelectionMode.Random(42L)).build()
        val generator = Deregex.compile("(?:a+b+){50}", options).withLength(100_000, 100_000)

        assertLimitExceeded("workSteps", 1_000_000L) { generator.generateAt(Long.MAX_VALUE) }
    }

    /** An iterator must neither skip the length that failed nor claim that it has no more values. It does not get a new budget either. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("art.galushko.deregex.limits.LimitCases#failingIterations")
    fun iteratorReportsTheSameLimitOnEveryRetry(case: FailingIteration) {
        val outcomes = assertTimeoutPreemptively(Duration.ofSeconds(30), ThrowingSupplier { case.retry() })

        assertThat(outcomes).isEqualTo(List(3) { case.outcome })
    }

    /** Each character costs a step per space before it. Index 4 fits into the limit, but the iterator must not leave out the four before it. */
    @Test
    fun randomIteratorStaysAtTheLimit() {
        val options = RegexOptions.builder()
            .selection(SelectionMode.Random(42L))
            .maxStates(1)
            .customSpaceChars(isolatedCharacters(24_000, first = 0x0100))
            .build()
        val generator = Deregex.compile("\\s|\\x{1F600}+", options).withLength(60, 124)
        val iterator = generator.values().iterator()

        assertThat(generator.generateAt(4L)).hasSize(62)
        repeat(3) {
            assertLimitExceeded("workSteps", 1_000_000L) { iterator.next() }
            assertLimitExceeded("workSteps", 1_000_000L) { iterator.hasNext() }
        }
    }

    @Test
    fun workLimitCountsForEachValueAndNotForTheIteration() {
        val prefixes = ('a'..'p').flatMap { first -> ('a'..'p').map { second -> "$first$second" } }
        val view = Deregex.compile("(${prefixes.joinToString("|")})z*").withLength(3_000, 3_000)

        val expected = prefixes.map { prefix -> prefix + "z".repeat(2_998) }
        assertThat(view.values().toList()).isEqualTo(expected)
        assertThat(expected.indices.map { index -> view.generateAt(index.toLong()) }).isEqualTo(expected)
        assertThat(view.cardinality()).isEqualTo(Cardinality.Exact(BigInteger.valueOf(256L)))
    }

    @Test
    fun failedNonMatchLeavesOtherLengthsUsable() {
        val generator = Deregex.compile("a", RegexOptions.builder().maxStates(2).maxOutputLength(1_000_000).build())
        val longest = generator.withLength(1_000_000, 1_000_000)

        repeat(2) {
            assertLimitExceeded("workSteps", 1_000_000L) { longest.generateNonMatching() }
            assertLimitExceeded("workSteps", 1_000_000L) { longest.generateNonMatchingOrNull() }
        }
        assertThat(generator.withLength(1, 10).generateNonMatching()).isEqualTo("b")
    }

    /** A thousand copies of the ranges would take far more than the memory for ranges, six different classes nearly fill it. */
    @ParameterizedTest(name = "{0}")
    @CsvSource(". | \uD800\uDC00", "\\D | \uD800\uDC00", "[\\D] | \uD800\uDC00", "[^\\x{10000}] | \uD800\uDC02", delimiter = '|')
    fun repeatedClassesShareTheirRanges(charClass: String, first: String) {
        val options = RegexOptions.DEFAULT.over(isolatedCharacters(24_576, first = 0x10000)).toBuilder().maxOutputLength(2_048).build()

        val generator = Deregex.compile(charClass.repeat(1_024), options)

        assertThat(generator.minLength).isEqualTo(2_048)
        assertThat(generator.generate()).isEqualTo(first.repeat(1_024))
    }

    @Test
    fun repeatedNegatedCustomSpacesShareTheirRanges() {
        val options = RegexOptions.builder().customSpaceChars(isolatedCharacters(24_576, first = 0x10000)).build()

        assertThat(Deregex.compile("\\S".repeat(1_024), options).generate()).isEqualTo("a".repeat(1_024))
    }

    private companion object {
        const val LONGEST_PATTERN: Int = 1_048_576

        /** Two alternatives that match the same strings, so that counting needs an automaton of about a million states. */
        const val AMBIGUOUS: String = "[ab]*a[ab]{20}|a[ab]*"
    }
}
