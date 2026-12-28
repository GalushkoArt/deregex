package art.galushko.deregex

import art.galushko.deregex.testsupport.over
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigInteger

/** Views of a generator that are limited to some lengths. */
class LengthViewTest {
    @ParameterizedTest(name = "{0} to {1}")
    @CsvSource(",,a bb", "0,1,a", "0,5,a bb", "2,,bb", ",1,a", "2,2,bb", "3,4,")
    fun viewKeepsOnlyTheValuesOfItsLengths(min: Int?, max: Int?, values: String?) {
        val expected = values?.split(" ").orEmpty()
        val generator = Deregex.compile("a|bb")

        // Bounds replace the ones of the view they are applied to, so it does not matter where a view comes from.
        for (base in listOf(generator, generator.withLength(0, 1), generator.withLength(3, 4))) {
            val view = base.withLength(min, max)
            assertThat(view.values().toList()).isEqualTo(expected)
            assertThat(view.cardinality()).isEqualTo(Cardinality.Exact(BigInteger.valueOf(expected.size.toLong())))
            assertThat(view.minLength).isEqualTo(expected.firstOrNull()?.length)
            assertThat(view.maxLength).isEqualTo(expected.lastOrNull()?.length)
            assertThat(view.generateOrNull()).isEqualTo(expected.firstOrNull())
        }
    }

    @Test
    fun viewKeepsPatternAndOptions() {
        val generator = Deregex.compile("a|bb", RegexOptions.DEFAULT.over("ab"))
        val view = generator.withLength(1, 1)

        assertThat(view.pattern).isEqualTo(generator.pattern)
        assertThat(view.options).isEqualTo(generator.options)
    }

    @Test
    fun viewWithoutValuesNamesItsLengths() {
        assertThatThrownBy { Deregex.compile("a|bb").withLength(3, 4).generate() }
            .isInstanceOf(UnsatisfiablePatternException::class.java)
            .hasMessage("Cannot generate value for pattern 'a|bb': no string with a length in 3..4 and allowed characters matches")
    }

    @ParameterizedTest(name = "{0} to {1}")
    @CsvSource(
        delimiter = '|',
        value = [
            "-1    |       | min must be in 0..10000, was -1",
            "      | -1    | max must be in 0..10000, was -1",
            "3     | 2     | min (3) must not be greater than max (2)",
            "10001 |       | min must be in 0..10000, was 10001",
            "      | 10001 | max must be in 0..10000, was 10001",
        ],
    )
    fun invalidLengthsAreRejected(min: Int?, max: Int?, message: String) {
        assertThatThrownBy { Deregex.compile("a|bb").withLength(min, max) }
            .isExactlyInstanceOf(IllegalArgumentException::class.java)
            .hasMessage(message)
    }

    @Test
    fun lengthsAreCutAtTheMaximumOutputLength() {
        val options = RegexOptions.builder().maxOutputLength(5).build()

        assertThat(Deregex.compile("a{2,}", options).maxLength).isEqualTo(5)
        assertThat(Deregex.compile("(?:aaa){1,4}", options).maxLength).isEqualTo(3)
        assertThat(Deregex.compile("a{6,}", options).minLength).isNull()
    }

    /** With 16 states there is no deterministic automaton, only the lengths are computed. */
    @ParameterizedTest(name = "maxStates = {0}")
    @ValueSource(ints = [16, 16_384])
    fun lengthsAreKnownOverTheStateLimit(maxStates: Int) {
        val options = RegexOptions.builder().charUniverse(CharUniverse.ofChars("ab")).maxStates(maxStates).maxOutputLength(64).build()
        val generator = Deregex.compile("(?:[ab]*a[ab]{25}|a[ab]{25,})", options)

        assertThat(generator.minLength to generator.maxLength).isEqualTo(26 to 64)
        assertThat(generator.generate()).isEqualTo("a".repeat(26))
        assertThat(generator.withLength(64, 64).generate()).isEqualTo("a".repeat(64))
    }

    /** Lengths count UTF-16 units, like `String.length`. */
    @Test
    fun supplementaryCharactersHaveLengthTwo() {
        val emoji = "\uD83D\uDE00"
        val generator = Deregex.compile("(?:a|$emoji){1,2}")

        assertThat(generator.minLength to generator.maxLength).isEqualTo(1 to 4)
        assertThat(generator.values().toList()).containsExactly("a", "aa", emoji, "a$emoji", "${emoji}a", emoji + emoji)
        assertThat(generator.withLength(2, 2).values().toList()).containsExactly("aa", emoji)
        assertThat(Deregex.compile(emoji).withLength(1, 1).generateOrNull()).isNull()
    }

    @Test
    fun longValuesWithOneSupplementaryCharacterAreCounted() {
        val emoji = "\uD83D\uDE00"
        val generator = Deregex.compile("(?:a|$emoji){100}")
        val view = generator.withLength(101, 101)

        assertThat(generator.minLength to generator.maxLength).isEqualTo(100 to 200)
        assertThat(view.cardinality()).isEqualTo(Cardinality.Exact(BigInteger.valueOf(100L)))
        assertThat(view.generate()).isEqualTo("a".repeat(99) + emoji)
        assertThat(view.generateAt(99L)).isEqualTo(emoji + "a".repeat(99))
    }
}
