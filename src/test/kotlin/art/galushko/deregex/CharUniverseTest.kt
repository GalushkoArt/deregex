package art.galushko.deregex

import art.galushko.deregex.testsupport.assertGenerates
import art.galushko.deregex.testsupport.over
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigInteger

/** The characters that open and negated classes choose from. */
class CharUniverseTest {
    @ParameterizedTest(name = "{1} characters")
    @MethodSource("builtInUniverses")
    fun builtInUniversesHaveTheirDocumentedSize(universe: CharUniverse, size: Long, first: Int, last: Int) {
        val generator = Deregex.compile(ANY_CHARACTER, RegexOptions.builder().charUniverse(universe).charOrdering(CharOrdering.CODE_POINT).build())

        assertThat(universe).hasToString("CharUniverse(size=$size)")
        assertThat(generator.cardinality()).isEqualTo(Cardinality.Exact(BigInteger.valueOf(size)))
        assertThat(generator.generate().codePointAt(0)).isEqualTo(first)
        assertThat(generator.generateAt(size - 1L).codePointAt(0)).isEqualTo(last)
    }

    @Test
    fun builtInUniversesDiffer() {
        assertThat(builtInUniverses().map { row -> row.get()[0] }).doesNotHaveDuplicates()
    }

    @Test
    fun builtInUniversesHaveNoSurrogates() {
        for (universe in listOf(CharUniverse.BMP, CharUniverse.UNICODE)) {
            val generator = Deregex.compile(ANY_CHARACTER, RegexOptions.builder().charUniverse(universe).build())
            assertThat(generator.withLength(1, 1).values().filter { value -> value.single().isSurrogate() }.toList()).isEmpty()
        }
    }

    @Test
    fun orderAndRepeatsOfCharactersDoNotMatter() {
        val universe = CharUniverse.ofChars("abc")

        assertThat(universe).hasToString("CharUniverse(size=3)")
        for (chars in listOf("cba", "aabbcc", "abcabc")) {
            assertThat(CharUniverse.ofChars(chars)).isEqualTo(universe).hasSameHashCodeAs(universe)
        }
        assertThat(universe).isNotEqualTo(CharUniverse.ofChars("abd")).isNotEqualTo(CharUniverse.ofChars("ab"))
        assertThat(CharUniverse.ofChars((' '..'~').joinToString(""))).isEqualTo(CharUniverse.ASCII_PRINTABLE)
    }

    @Test
    fun surrogatePairIsOneCharacter() {
        val face = "\uD83D\uDE00"
        val rocket = "\uD83D\uDE80"
        val universe = CharUniverse.ofChars("${rocket}a$face$rocket")

        assertThat(universe).hasToString("CharUniverse(size=3)")
        assertGenerates(".", "a", face, rocket, options = RegexOptions.builder().charUniverse(universe).build())
    }

    @Test
    fun millionsOfRepeatedCharactersAreAccepted() {
        assertThat(CharUniverse.ofChars("a".repeat(12 * 1_048_576))).isEqualTo(CharUniverse.ofChars("a"))
    }

    @ParameterizedTest(name = "{2}")
    @MethodSource("invalidCharacters")
    fun invalidCharactersAreRejected(chars: String, message: String) {
        assertThatThrownBy { CharUniverse.ofChars(chars) }
            .isExactlyInstanceOf(IllegalArgumentException::class.java)
            .hasMessage(message)
    }

    /** What the pattern names itself is generated in any case, also when the universe has none of it. */
    @ParameterizedTest(name = "{0} over {1}")
    @CsvSource(
        ".      , ab1, a b 1",
        "[^a]   , ab1, b 1",
        "\\w    , ab1, a b 1",
        "\\D    , ab1, a b",
        "\\d    , ab1, 1",
        "\\d    , ab , 0 1 2 3 4 5 6 7 8 9",
        "x      , ab1, x",
        "[x-z]  , ab1, x y z",
        "[a-c]  , ab1, a b c",
        "[x[^a]], ab1, b x 1",
        "[\\d&&[^1]], ab1, 0 2 3 4 5 6 7 8 9",
        "[\\d&&\\d] , ab , 0 1 2 3 4 5 6 7 8 9",
        "[\\w&&[^a]], ab1, b 1",
        "[\\w&&\\d&&[^1]], ab1, 0 2 3 4 5 6 7 8 9",
    )
    fun universeLimitsOpenClassesOnly(pattern: String, universe: String, values: String) {
        assertGenerates(pattern, *values.split(" ").toTypedArray(), options = RegexOptions.DEFAULT.over(universe))
    }

    /** An intersection removes the digits and letters that the pattern names, so nothing is left that could be generated. */
    @ParameterizedTest
    @CsvSource(
        "\\D                              , 1",
        "[\\d\\D&&\\D]                     , 1",
        "[\\p{L}\\P{L}&&\\d\\D&&[^\\d\\p{L}]], 1",
        "[[x&&y]\\D&&\\D]                 , 1",
        "[[x-z&&[^y-z]&&[^x]]\\D&&[^a]]  , 1",
        "[[\\d&&\\D]\\D&&\\D]               , 1",
        "[[\\d&&\\D]\\S&&\\S]               , ' '",
    )
    fun negatedClassOutsideTheUniverseGeneratesNothing(pattern: String, universe: String) {
        val options = RegexOptions.DEFAULT.over(universe)

        assertThat(Deregex.compile(pattern, options).cardinality()).isEqualTo(Cardinality.Exact(BigInteger.ZERO))
    }

    /** A pattern without anchors is found inside of longer strings, whose other characters come from the universe. */
    @Test
    fun universeFillsTheRestOfALongerString() {
        val options = RegexOptions.ECMA_262.over("ab")

        assertThat(Deregex.compile("x", options).withLength(2, 2).values().toList()).containsExactly("ax", "bx", "xa", "xb")
        // The printable ASCII characters and the control characters of the class make 128 characters of the first
        // position. Strings of two of them, or of one and a printable one on either side: 128 * 95 + 33 * 95.
        assertThat(Deregex.compile("[\\x00-\\x7F]", RegexOptions.ECMA_262).withLength(2, 2).cardinality())
            .isEqualTo(Cardinality.Exact(BigInteger.valueOf(128L * 95L + 33L * 95L)))
    }

    private companion object {
        const val ANY_CHARACTER: String = "\\d|\\D"

        @JvmStatic
        fun builtInUniverses(): List<Arguments> = listOf(
            arguments(CharUniverse.ASCII_PRINTABLE, 95L, 0x20, 0x7E),
            arguments(CharUniverse.ASCII, 128L, 0, 0x7F),
            arguments(CharUniverse.LATIN_1_PRINTABLE, 190L, 0x20, 0xFF),
            arguments(CharUniverse.BMP, 63_488L, 0, 0xFFFF),
            arguments(CharUniverse.UNICODE, 1_112_064L, 0, 0x10FFFF),
        )

        @JvmStatic
        fun invalidCharacters(): List<Arguments> = listOf(
            arguments("", "chars must not be empty", "nothing"),
            arguments("\uD800", "chars contains an unpaired high surrogate at index 0", "high surrogate"),
            arguments("ab\uDBFF", "chars contains an unpaired high surrogate at index 2", "high surrogate at the end"),
            arguments("\uD800a", "chars contains an unpaired high surrogate at index 0", "high surrogate before a letter"),
            arguments("\uDC00", "chars contains an unpaired low surrogate at index 0", "low surrogate"),
            arguments("\uDC00\uD800", "chars contains an unpaired low surrogate at index 0", "reversed pair"),
            arguments("a\uDFFFb", "chars contains an unpaired low surrogate at index 1", "low surrogate between letters"),
        )
    }
}
