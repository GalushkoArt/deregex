package art.galushko.deregex.matching

import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.testsupport.ECMA_FULL
import art.galushko.deregex.testsupport.assertEndsSoon
import art.galushko.deregex.testsupport.assertGenerates
import art.galushko.deregex.testsupport.assertGeneratesCharacters
import art.galushko.deregex.testsupport.assertSyntaxError
import art.galushko.deregex.testsupport.assertUnsupported
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

/**
 * ECMA classes that mean one thing with the flag `u` and another one with the flag `v`, which adds nested classes,
 * subtraction, and intersection. The library reads classes like the flag `u` and rejects what only makes sense with `v`.
 */
class EcmaSetOperationsTest {
    @Test
    fun stringLiteralsAreUnsupported() {
        assertUnsupported("[\\q{ab}]", 1, "ECMA-262 v-flag string literal \\q{...}", ECMA_FULL)
    }

    @ParameterizedTest
    @CsvSource("[a--b],2", "[[a]--[b]],4", "[\\w--[a-z]],3", "[\\d--\\d],3")
    fun subtractionIsUnsupported(pattern: String, index: Int) {
        assertUnsupported(pattern, index, "ECMA-262 v-flag character class set subtraction '--'", ECMA_FULL)
    }

    @ParameterizedTest
    @CsvSource("[[a-z]&&[a-f]],6", "[\\w&&[a-z]],3", "[a&&[b]],2", "[[a]&&[b]&&[c]],4")
    fun intersectionIsUnsupported(pattern: String, index: Int) {
        assertUnsupported(pattern, index, "ECMA-262 v-flag character class set intersection '&&'", ECMA_FULL)
    }

    @Test
    fun ampersandsWithoutANestedClassAreLiterals() {
        assertGeneratesCharacters("[a&&b]", "ab&", ECMA_FULL)
        assertGeneratesCharacters("[a&&[]", "a&[", ECMA_FULL)
        assertGeneratesCharacters("[a&&[b]", "ab&[", ECMA_FULL)
        assertGenerates("[[]&&[a]", "[&&a", options = ECMA_FULL)
    }

    @Test
    fun openingBracketInAClassIsALiteral() {
        assertGeneratesCharacters("[[a]", "a[", ECMA_FULL)
        assertGenerates("[[a]]", "a]", "[]", options = ECMA_FULL)
        assertGenerates("[[a]--[b]", "a--b", "[--b", options = ECMA_FULL)
    }

    /** Two hyphens in a row can also be a range that starts or ends with a hyphen. */
    @Test
    fun doubleHyphenThatFormsARangeIsValid() {
        assertGeneratesCharacters("[!--ab]", "ab!\"#$%&'()*+,-", ECMA_FULL)
        assertGeneratesCharacters("[!--]", "!\"#$%&'()*+,-", ECMA_FULL)
        assertGeneratesCharacters("[\\x20--0-9]", "0123456789!\"#$%&'()*+,- ", ECMA_FULL)
        assertGeneratesCharacters("[---]", "-", ECMA_FULL)
        assertGeneratesCharacters("[+--]", "+,-", ECMA_FULL)
        assertGeneratesCharacters("[--0]", "0-./", ECMA_FULL)
        assertGeneratesCharacters("[a-c--.]", "abc-.", ECMA_FULL)
        assertGeneratesCharacters("[a-z--a]", inReadableOrder('-'..'z'), ECMA_FULL)
        assertGeneratesCharacters("[\\--/]", "-./", ECMA_FULL)
    }

    @Test
    fun rangesUpToALetterMayStartWithAHyphen() {
        for (pattern in listOf("[--a]", "[\\--a]")) {
            assertGeneratesCharacters(pattern, inReadableOrder('-'..'a'), ECMA_FULL)
        }
        assertGeneratesCharacters("[!-a]", inReadableOrder('!'..'a'), ECMA_FULL)
    }

    @Test
    fun doubleHyphenThatFormsAReversedRangeIsInvalid() {
        assertSyntaxError("[a--]", 1, "Reversed character range in character class", ECMA_FULL)
        assertSyntaxError("[a---b]", 1, "Reversed character range in character class", ECMA_FULL)
        assertSyntaxError("[--!]", 1, "Reversed character range in character class", ECMA_FULL)
        assertSyntaxError("[[a]--[b", 6, "Unclosed character class", ECMA_FULL)
    }

    /** The parser looks ahead to decide whether a bracket belongs to a nested class. Doing that for each bracket took minutes. */
    @ParameterizedTest
    @ValueSource(ints = [0, 1, 99_999])
    fun manyBracketsAreReadInOnePass(closing: Int) {
        val options = ECMA_FULL.toBuilder().maxPatternLength(262_144).build()
        val pattern = "[".repeat(100_000) + "]".repeat(closing)

        assertEndsSoon {
            when (closing) {
                0 -> assertSyntaxError(pattern, 0, "Unclosed character class", options)
                1 -> assertGenerates(pattern, "[", options = options)
                else -> assertThatThrownBy { assertGenerates(pattern, options = options) }
                    .isInstanceOf(RegexLimitExceededException::class.java)
            }
        }
    }

    private companion object {
        /** Lowercase letters come first, then uppercase letters, digits, and all signs. */
        private fun inReadableOrder(range: CharRange): String =
            listOf('a'..'z', 'A'..'Z', '0'..'9').joinToString("") { group -> range.filter { ch -> ch in group }.joinToString("") } +
                range.filterNot { ch -> ch.isLetterOrDigit() }.joinToString("")
    }
}
