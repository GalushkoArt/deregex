package art.galushko.deregex

import art.galushko.deregex.testsupport.AmbiguousPatterns
import art.galushko.deregex.testsupport.ECMA_FULL
import art.galushko.deregex.testsupport.assertGenerates
import art.galushko.deregex.testsupport.assertMatchesNothing
import art.galushko.deregex.testsupport.assertSyntaxError
import art.galushko.deregex.testsupport.assertUnsupported
import art.galushko.deregex.testsupport.compile
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatExceptionOfType
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigInteger

/** Compiling a pattern and generating its values one by one, by index, and as a sequence. */
class DeregexTest {
    @Test
    fun generatorKeepsItsPatternAndOptions() {
        val generator = Deregex.compile("^[A-Z]{2}$", ECMA_FULL)

        assertThat(generator.pattern).isEqualTo("^[A-Z]{2}$")
        assertThat(generator.options).isSameAs(ECMA_FULL)
        assertThat(Deregex.compile("a").options).isSameAs(RegexOptions.DEFAULT)
    }

    @Test
    fun valuesComeOneByOneByIndexAndAsASequence() {
        val expected = listOf("a", "b", "aa", "ab", "ba", "bb")
        val generator = Deregex.compile("[ab]{1,2}")

        assertGenerates("[ab]{1,2}", *expected.toTypedArray())
        assertThat(generator.generate()).isEqualTo("a")
        assertThat(generator.generateOrNull()).isEqualTo("a")
        assertThat(expected.indices.map { index -> generator.generateAt(index.toLong()) }).isEqualTo(expected)
        assertThat(generator.minLength to generator.maxLength).isEqualTo(1 to 2)
    }

    @Test
    fun invalidPatternIsRejectedWhenItIsCompiled() {
        assertSyntaxError("(abc", index = 0, detail = "Unclosed group")
        assertUnsupported("(a)\\1", index = 3, feature = "backreference")
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["[ab]{1,2}", AmbiguousPatterns.HUGE])
    fun negativeIndexIsRejected(pattern: String) {
        val generator = compile(pattern)

        // The index is wrong whatever the pattern matches, so this comes before the empty range of lengths.
        for (view in listOf(generator, generator.withLength(0, 0))) {
            assertThatExceptionOfType(IndexOutOfBoundsException::class.java)
                .isThrownBy { view.generateAt(-1L) }
                .withMessage("Index must be non-negative, was -1")
        }
    }

    /** Also without a deterministic automaton, where the end is only found by walking there. */
    @ParameterizedTest(name = "maxStates = {0}")
    @ValueSource(ints = [32, 16_384])
    fun indexPastTheLastValueIsRejected(maxStates: Int) {
        val view = compile(AmbiguousPatterns.HUGE) { maxStates(maxStates) }.withLength(1, 2)

        assertThat(view.values().toList()).containsExactly("a", "aa", "ab")
        assertThat(view.generateAt(2L)).isEqualTo("ab")
        for (index in listOf(3L, 4L, Long.MAX_VALUE)) {
            assertThatExceptionOfType(IndexOutOfBoundsException::class.java).isThrownBy { view.generateAt(index) }
        }
    }

    @Test
    fun patternWithoutMatchesHasNoValues() {
        assertMatchesNothing("[]", ECMA_FULL)
        val generator = Deregex.compile("[]", ECMA_FULL)

        assertThat(generator.minLength to generator.maxLength).isEqualTo(null to null)
        assertThat(generator.values().toList()).isEmpty()
        assertThat(generator.cardinality()).isEqualTo(Cardinality.Exact(BigInteger.ZERO))
        assertThatThrownBy { generator.generate() }
            .isInstanceOf(UnsatisfiablePatternException::class.java)
            .hasMessage("Cannot generate value for pattern '[]': no string with a length in 0..10000 and allowed characters matches")
        assertThatThrownBy { generator.generateAt(1L) }.isInstanceOf(UnsatisfiablePatternException::class.java)
    }

    @Test
    fun outputLengthZeroAllowsOnlyTheEmptyString() {
        val options = RegexOptions.builder().maxOutputLength(0).build()

        assertMatchesNothing("a", options)
        assertThat(Deregex.compile("a", options).generateNonMatching()).isEmpty()
        assertGenerates("a*", "", options = options)
        assertThat(Deregex.compile("a*", options).generateNonMatchingOrNull()).isNull()
    }

    @Test
    fun repeatedCallsAndNewInstancesGiveTheSameResults() {
        val results = { generator: Deregex ->
            listOf(generator.values().take(25).toList(), generator.generate(), generator.generateNonMatching(), generator.cardinality())
        }
        val generator = Deregex.compile("[a-c]{1,3}(x|y)")
        val first = results(generator)

        assertThat(results(generator)).isEqualTo(first)
        assertThat(results(Deregex.compile("[a-c]{1,3}(x|y)"))).isEqualTo(first)
    }

    @Test
    fun iteratorsAreIndependent() {
        val values = Deregex.compile("[ab]{1,2}").values()
        val first = values.iterator()
        val second = values.iterator()

        assertThat(List(3) { first.next() }).containsExactly("a", "b", "aa")
        assertThat(second.next()).isEqualTo("a")
        assertThat(first.asSequence().toList()).containsExactly("ab", "ba", "bb")
        assertThat(second.asSequence().toList()).containsExactly("b", "aa", "ab", "ba", "bb")
    }

    @Test
    fun iteratorThrowsPastTheLastValue() {
        val iterator = Deregex.compile("a").values().iterator()
        iterator.next()

        repeat(2) {
            assertThat(iterator.hasNext()).isFalse()
            assertThatThrownBy { iterator.next() }.isInstanceOf(NoSuchElementException::class.java)
        }
    }

    @Test
    fun estimatedMemoryCoversWhatIsRetained() {
        val small = Deregex.compile("a").estimatedMemoryBytes()
        val longPattern = Deregex.compile("a".repeat(10_000)).estimatedMemoryBytes()
        val manySpaces = compile("a") { customSpaceChars("a".repeat(12 * MIB)) }.estimatedMemoryBytes()

        assertThat(small).isPositive()
        // Both texts are kept, at one or two bytes for each character.
        assertThat(longPattern - small).isGreaterThanOrEqualTo(10_000L)
        assertThat(manySpaces - small).isGreaterThanOrEqualTo(12L * MIB)
    }

    @Test
    fun estimatedMemoryGrowsWithTheFirstNonMatch() {
        val generator = Deregex.compile("[a-c]{1,3}(x|y)")
        val before = generator.estimatedMemoryBytes()

        generator.generateNonMatching()

        assertThat(generator.estimatedMemoryBytes()).isGreaterThan(before)
    }

    private companion object {
        const val MIB: Int = 1_048_576
    }
}
