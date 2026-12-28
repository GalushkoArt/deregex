package art.galushko.deregex.matching

import art.galushko.deregex.Cardinality
import art.galushko.deregex.CharOrdering
import art.galushko.deregex.Deregex
import art.galushko.deregex.MatchMode
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.UnsupportedRegexFeatureException
import art.galushko.deregex.testsupport.BruteForceOracle
import art.galushko.deregex.testsupport.JdkComparison
import art.galushko.deregex.testsupport.PatternOracle
import art.galushko.deregex.testsupport.over
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import kotlin.random.Random

/** Compares the Java dialect with `java.util.regex`, which is asked about every short string over a small alphabet. */
class JdkOracleTest {
    @ParameterizedTest
    @MethodSource("patternsWithNonMatchingValue")
    fun everyMethodAgreesWithTheOracle(pattern: String, alphabet: String, maxLength: Int, options: RegexOptions, nonMatching: String) {
        val expected = BruteForceOracle.matchingStrings(pattern, alphabet, maxLength, options.matchMode, options.charOrdering)
        val generator = Deregex.compile(pattern, options.over(alphabet).toBuilder().maxOutputLength(maxLength).build())

        assertThat(generator.values().toList()).containsExactlyElementsOf(expected)
        assertThat(generator.cardinality()).isEqualTo(Cardinality.Exact(expected.size.toBigInteger()))
        assertThat(listOf(generator.minLength, generator.maxLength)).containsExactly(expected.first().length, expected.last().length)
        assertThat(generator.generate()).isEqualTo(expected.first())
        assertThat(expected.indices.map { index -> generator.generateAt(index.toLong()) }).isEqualTo(expected)
        assertThat(generator.generateNonMatching()).isEqualTo(nonMatching)
        PatternOracle.assertDoesNotMatch(pattern, nonMatching, options.matchMode)
    }

    @ParameterizedTest
    @CsvSource("^a$,4", "(?m)^a$,19", "(?d)^a$,2")
    fun numberOfStringsWithLineTerminatorsAroundALetter(pattern: String, count: Int) {
        assertThat(BruteForceOracle.matchingStrings(pattern, "a\n\r", maxLength = 3, MatchMode.SUBSTRING)).hasSize(count)
        JdkComparison.assertSameStrings(pattern, "a\n\r", maxLength = 3, MatchMode.SUBSTRING)
    }

    @ParameterizedTest
    @EnumSource(MatchMode::class)
    fun randomPatternsMatchTheSameStrings(matchMode: MatchMode) {
        val random = Random(20_260_331)
        var supported = 0

        repeat(2_000) {
            val pattern = randomPattern(random, depth = 3)
            try {
                JdkComparison.assertSameStrings(pattern, "ab-", maxLength = 4, matchMode)
                supported++
            } catch (_: UnsupportedRegexFeatureException) {
                // For example, a repeated part that can be empty in some places only.
            }
        }

        assertThat(supported).isGreaterThan(1_500)
    }

    @Test
    fun randomClassesMatchTheSameCharacters() {
        val random = Random(20_260_331)
        // ASCII and what the items of the classes are about: Greek, letters with case above U+FFFF, and emoji.
        val characters = ((0..0x7F) + (0x0370..0x03FF) + (0x10400..0x1044F) + (0x1F5F0..0x1F650)).toIntArray()

        repeat(400) {
            val charClass = "(?${listOf("", "i", "iu", "U", "x").random(random)}:${randomClass(random, depth = 2)})"
            JdkComparison.assertSameCharacters(charClass, characters)
        }
    }

    @Test
    fun oracleSortsLikeTheReadableOrder() {
        val ranks = mapOf(
            'a' to 0, '!' to 62, '~' to 93, ' ' to 94, '\u00E0' to 95, '\u00DF' to 126, '\n' to 1_111_996, '\r' to 1_111_997, '\t' to 1_111_998,
            '\u000C' to 1_111_999, '\u000B' to 1_112_000, '\u0000' to 1_112_005, '\u009F' to 1_112_063,
        )

        assertThat(ranks.mapValues { (ch, _) -> BruteForceOracle.readableRank(ch.code) }).isEqualTo(ranks)
        assertThat(BruteForceOracle.matchingStrings("[\\s\\S]", " ~\n\r\t\u000C\u000B!{a", maxLength = 1).joinToString(""))
            .isEqualTo("a!{~ \n\r\t\u000C\u000B")
    }

    @Test
    fun oracleCountsUtf16Units() {
        val grinning = "\uD83D\uDE00"

        assertThat(BruteForceOracle.matchingStrings("(?:a|$grinning){1,2}", "a$grinning", maxLength = 4))
            .containsExactly("a", "aa", grinning, "a$grinning", "${grinning}a", grinning + grinning)
        assertThatThrownBy { BruteForceOracle.matchingStrings("a", "\uD800", maxLength = 1) }.isExactlyInstanceOf(IllegalArgumentException::class.java)
    }

    private companion object {
        private val ATOMS: List<String> = listOf(
            "a", "b", "-", ".", "ab", "[ab]", "[^a]", "\\w", "\\W", "[a-b&&[^b]]", "\\Qa-\\E", "\\x61", "",
        )
        private val ASSERTIONS: List<String> = listOf("^", "$", "\\b", "\\B", "\\A", "\\z", "\\Z", "(?=a)", "(?!b)", "(?<=a)", "(?<!b)")
        private val QUANTIFIERS: List<String> = listOf("?", "*", "+", "{2}", "{0,2}", "{1,2}", "{2,}", "??", "*?", "+?", "{1,2}?", "{0}", "{1}")
        private val CLASS_ITEMS: List<String> = listOf(
            "\\pL", "\\PL", "\\p{Lu}", "\\P{Lu}", "\\pN", "\\p{IsGreek}", "\\p{IsLatin}", "\\p{IsHan}", "\\p{IsEmoji}", "\\P{IsEmoji}",
            "\\p{InEmoticons}", "\\p{Cn}", "\\P{Cn}", "\\p{Co}", "\\p{javaLowerCase}", "\\p{IsAlphabetic}", "\\p{ASCII}", "\\P{ASCII}", "\\d", "\\D",
            "\\s", "\\S", "\\W", "\\H", "a", "b-y", "\\x{1F600}", "\\x{1F600}-\\x{1F64F}", "\\x{10400}", "\\x{10428}", "\\x{10000}-\\x{10FFFF}",
            "\\x{E000}-\\x{10010}",
        )

        /** A pattern of [depth] nested groups at most. Quantifiers stand behind groups only, so that they repeat the whole part. */
        private fun randomPattern(random: Random, depth: Int): String = when (if (depth == 0) 0 else random.nextInt(8)) {
            0, 1 -> ATOMS.random(random)
            2 -> ASSERTIONS.random(random)
            3, 4 -> randomPattern(random, depth - 1) + randomPattern(random, depth - 1)
            5 -> "(?:${randomPattern(random, depth - 1)}|${randomPattern(random, depth - 1)})"
            6 -> "(${randomPattern(random, depth - 1)})${QUANTIFIERS.random(random)}"
            else -> "(?:${randomPattern(random, depth - 1)})${QUANTIFIERS.random(random)}"
        }

        private fun randomClass(random: Random, depth: Int): String = buildString {
            append(if (random.nextInt(3) == 0) "[^" else "[")
            repeat(1 + random.nextInt(3)) { operand ->
                if (operand > 0) append("&&")
                append(CLASS_ITEMS.random(random))
                // More items after a nested class would make the next `&&` unsupported.
                append(if (depth > 0 && random.nextBoolean()) randomClass(random, depth - 1) else CLASS_ITEMS.random(random))
            }
            append(']')
        }

        @JvmStatic
        fun patternsWithNonMatchingValue(): List<Arguments> {
            val full = RegexOptions.DEFAULT
            val search = full.toBuilder().matchMode(MatchMode.SUBSTRING).build()
            val byCodePoint = full.toBuilder().charOrdering(CharOrdering.CODE_POINT).build()

            return listOf(
                arguments("aba", "ab", 5, full, "aaa"),
                arguments("a|b|ab", "ab", 5, full, "c"),
                arguments("(a|a)|[ab]|a", "ab", 5, full, "c"),
                arguments("(ab|ba)+", "ab", 6, full, "aa"),
                arguments("(a?){1,4}", "ab", 5, full, "b"),
                arguments("a*b?", "ab", 5, full, "c"),
                arguments(".a.", "abc", 4, full, "aa\n"),
                arguments("[^a]{1,3}", "abc", 4, full, "a"),
                arguments("ab", "ab", 5, search, "aa"),
                arguments("a|aa", "ab", 4, search, "b"),
                arguments("[aA0]{1,3}", "aA0", 3, byCodePoint, "\u0000"),
                arguments("[aA0]{1,3}", "aA0", 3, full, "b"),
            )
        }
    }
}
