package art.galushko.deregex.matching

import art.galushko.deregex.Cardinality
import art.galushko.deregex.Deregex
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.testsupport.BOTH_DIALECTS
import art.galushko.deregex.testsupport.ECMA_FULL
import art.galushko.deregex.testsupport.assertGenerates
import art.galushko.deregex.testsupport.assertSyntaxError
import art.galushko.deregex.testsupport.assertUnsupported
import art.galushko.deregex.testsupport.over
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.math.BigInteger

/** Characters above U+FFFF, which take two UTF-16 units, called surrogates, in patterns and values. */
class SurrogatePairTest {
    @Test
    fun pairIsOneCharacter() {
        for (options in BOTH_DIALECTS) {
            assertGenerates(GRINNING, GRINNING, options = options)
            assertGenerates("[$GRINNING]", GRINNING, options = options)
            assertGenerates("\\uD83D\\uDE00", GRINNING, options = options)
            assertGenerates("[\\uD83D\\uDE00]", GRINNING, options = options)
            assertGenerates("\\uD800\\uDC00\\uDBFF\\uDFFF", "\uD800\uDC00\uDBFF\uDFFF", options = options)
        }
        assertGenerates("\\x{1F600}", GRINNING)
        assertGenerates("\\u{1F600}", GRINNING, options = ECMA_FULL)
    }

    @Test
    fun quantifierRepeatsTheWholePair() {
        for (options in BOTH_DIALECTS) {
            assertGenerates("$GRINNING{2}", GRINNING + GRINNING, options = options)
            assertGenerates("\\uD83D\\uDE00?", "", GRINNING, options = options)
        }
    }

    @Test
    fun rangeOfPairs() {
        val threeFaces = arrayOf(GRINNING, "\uD83D\uDE01", "\uD83D\uDE02")

        for (options in BOTH_DIALECTS) {
            assertGenerates("[\\uD83D\\uDE00-\\uD83D\\uDE02]", *threeFaces, options = options)
            assertGenerates("[$GRINNING-\uD83D\uDE02]", *threeFaces, options = options)
            assertGenerates("[^\\uD83D\\uDE00]", "a", options = options.over("a$GRINNING"))
            assertSyntaxError("[\\uD83D\\uDE02-\\uD83D\\uDE00]", 1, "Reversed character range in character class", options)
        }
    }

    /** The class of all characters that XML 1.0 allows, written with UTF-16 units. */
    @Test
    fun classMayMixPairsAndSingleUnits() {
        val xmlText = Deregex.compile("[\\t\\n\\r\\u0020-\\uD7FF\\uE000-\\uFFFD\\uD800\\uDC00-\\uDBFF\\uDFFF]*")

        assertThat(xmlText.generate()).isEmpty()
        assertThat(xmlText.withLength(1, 1).generate()).isEqualTo("a")
        assertThat(xmlText.withLength(1, 1).cardinality()).isEqualTo(Cardinality.Exact(BigInteger.valueOf(3L + 0xD7E0 + 0x1FFE)))
        assertThat(xmlText.withLength(2, 2).cardinality())
            .isEqualTo(Cardinality.Exact(BigInteger.valueOf(3L + 0xD7E0 + 0x1FFE).pow(2) + BigInteger.valueOf(0x100000)))
    }

    /** Trivia between the two escapes does not separate them, as in the JDK. */
    @Test
    fun commentsModeAllowsSpaceBetweenEscapedHalves() {
        assertGenerates("(?x)\\uD83D \\uDE00", GRINNING)
        assertGenerates("(?x)[\\uD83D \\uDE00]", GRINNING)
    }

    /** No generated value may contain half of a character, so a pattern may not ask for one. */
    @Test
    fun halfOfAPairIsUnsupported() {
        for (options in BOTH_DIALECTS) {
            assertUnsupported("a\\uD83D", 1, "unpaired high surrogate", options)
            assertUnsupported("a\\uD83D\\u0041", 1, "unpaired high surrogate", options)
            assertUnsupported("a\\uDE00", 1, "unpaired low surrogate", options)
            assertUnsupported("\\uDE00\\uD83D", 0, "unpaired low surrogate", options)
            assertUnsupported("\uD83D", 0, "unpaired surrogate", options)
            assertUnsupported("a\uDE00", 1, "unpaired surrogate", options)
            assertUnsupported("[a\\uD83D]", 2, "unpaired high surrogate", options)
            assertUnsupported("[\\uD800-\\uDBFF][\\uDC00-\\uDFFF]", 1, "unpaired high surrogate", options)
        }
        assertUnsupported("\\Q\uD83D\\E\uDE00", 2, "unpaired surrogate")
        assertUnsupported("(?x)\uD83D \uDE00", 4, "unpaired surrogate")
    }

    @Test
    fun rawAndEscapedHalvesDoNotFormAPair() {
        for (options in BOTH_DIALECTS) {
            assertUnsupported("\\uD83D\uDE00", 0, "unpaired high surrogate", options)
            assertUnsupported("\uD83D\\uDE00", 0, "unpaired surrogate", options)
            assertUnsupported("[\\uD83D\uDE00]", 1, "unpaired high surrogate", options)
            assertUnsupported("[\uD83D\\uDE00]", 1, "unpaired surrogate", options)
        }
        assertUnsupported("\\uD83D\\u{DE00}", 0, "unpaired high surrogate", ECMA_FULL)
    }

    @Test
    fun bracedEscapeOfASurrogateIsUnsupported() {
        val feature = "surrogate code point in braced escape"

        assertUnsupported("\\x{D83D}\\x{DE00}", 0, feature)
        assertUnsupported("\\x{00000000D800}", 0, feature)
        assertUnsupported("[\\x{00000000DFFF}]", 1, feature)
        assertUnsupported("\\u{00000000D800}", 0, feature, ECMA_FULL)
        assertUnsupported("[\\u{00000000DFFF}]", 1, feature, ECMA_FULL)
    }

    @Test
    fun lengthCountsUtf16Units() {
        val face = Deregex.compile(GRINNING)
        val mixed = Deregex.compile("(?:a|$GRINNING){1,2}")

        assertThat(listOf(face.minLength, face.maxLength)).containsExactly(2, 2)
        assertThat(face.withLength(1, 1).generateOrNull()).isNull()
        assertThat(listOf(mixed.minLength, mixed.maxLength)).containsExactly(1, 4)
        assertGenerates("(?:a|$GRINNING){1,2}", "a", "aa", GRINNING, "a$GRINNING", "${GRINNING}a", GRINNING + GRINNING)
    }

    @Test
    fun longRepeatOfOneAndTwoUnitCharacters() {
        val mixed = Deregex.compile("(?:a|$GRINNING){100}")
        val oneFace = mixed.withLength(101, 101)

        assertThat(listOf(mixed.minLength, mixed.maxLength)).containsExactly(100, 200)
        assertThat(mixed.generate()).isEqualTo("a".repeat(100))
        assertThat(oneFace.cardinality()).isEqualTo(Cardinality.Exact(BigInteger.valueOf(100)))
        assertThat(oneFace.generate()).isEqualTo("a".repeat(99) + GRINNING)
        assertThat(oneFace.generateAt(99)).isEqualTo(GRINNING + "a".repeat(99))
    }

    @Test
    fun dotMatchesAWholePair() {
        for (options in listOf(RegexOptions.DEFAULT, ECMA_FULL)) {
            assertGenerates(".", "a", GRINNING, options = options.over("a$GRINNING"))
            assertGenerates("^.$GRINNING.$", "a${GRINNING}a", options = options.over("a"))
        }
    }

    private companion object {
        private const val GRINNING: String = "\uD83D\uDE00"
    }
}
