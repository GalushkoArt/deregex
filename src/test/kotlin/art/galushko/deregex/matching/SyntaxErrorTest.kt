package art.galushko.deregex.matching

import art.galushko.deregex.testsupport.BOTH_DIALECTS
import art.galushko.deregex.testsupport.ECMA_FULL
import art.galushko.deregex.testsupport.assertSyntaxError
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

/** Invalid patterns, each with the index of the construct that is wrong and the reason. */
class SyntaxErrorTest {
    @Test
    fun parenthesesMustBeBalanced() {
        assertSyntaxError("(abc", 0, "Unclosed group")
        assertSyntaxError("a(b(c)", 1, "Unclosed group")
        assertSyntaxError("(?:a", 0, "Unclosed group")
        assertSyntaxError("(?=a", 0, "Unclosed group")
        assertSyntaxError("ab)c", 2, "Unmatched closing parenthesis")
        assertSyntaxError("(a))", 3, "Unmatched closing parenthesis")
    }

    @Test
    fun groupHeadersMustBeComplete() {
        assertSyntaxError("a(?", 1, "Unclosed group header '(?'")
        assertSyntaxError("(?<", 0, "Incomplete group header '(?<'")
        assertSyntaxError("(?<x", 0, "Invalid or unclosed named group")
        assertSyntaxError("(?<>a)", 0, "Invalid or unclosed named group")
    }

    @Test
    fun inlineFlagsMustBeKnownAndClosed() {
        assertSyntaxError("(?q)a", 0, "Unknown inline flag 'q'")
        assertSyntaxError("a(?iq:a)", 1, "Unknown inline flag 'q'")
        assertSyntaxError("(?q)a", 0, "Unknown inline flag 'q'", ECMA_FULL)
        assertSyntaxError("(?i", 0, "Unclosed inline flag group")
        assertSyntaxError("(?i-", 0, "Unclosed inline flag group")
    }

    @Test
    fun quantifiersNeedSomethingToRepeat() {
        assertSyntaxError("*abc", 0, "Dangling quantifier '*'")
        assertSyntaxError("a|+b", 2, "Dangling quantifier '+'")
        assertSyntaxError("(*a)", 1, "Dangling quantifier '*'")
        assertSyntaxError("(?i)*a", 4, "Dangling quantifier '*'")
        assertSyntaxError("a|{2}", 2, "Dangling quantifier")
    }

    @Test
    fun quantifiersCannotBeStacked() {
        for (options in BOTH_DIALECTS) {
            assertSyntaxError("a{2}{3}", 4, "Stacked quantifier is not allowed", options)
            assertSyntaxError("a**", 2, "Stacked quantifier is not allowed", options)
            assertSyntaxError("a+*", 2, "Stacked quantifier is not allowed", options)
        }
    }

    @Test
    fun quantifierBoundsMustBeValid() {
        assertSyntaxError("a{5,2}", 1, "Reversed quantifier bounds {5,2}")
        assertSyntaxError("a{5,2}", 1, "Reversed quantifier bounds {5,2}", ECMA_FULL)
        assertSyntaxError("a{2147483648}", 1, "Quantifier bound exceeds Int.MAX_VALUE")
        assertSyntaxError("a{1,99999999999}", 1, "Quantifier bound exceeds Int.MAX_VALUE")
    }

    @ParameterizedTest
    @ValueSource(strings = ["a{b", "a{", "a{2", "a{2,", "a{2,3", "a{,3}", "a{ 2}", "a{2 }", "a{\\Q2\\E}", "a{ \\Q\\E2}"])
    fun javaBraceMustStartAQuantifier(pattern: String) {
        assertSyntaxError(pattern, 1, "Illegal repetition quantifier")
    }

    @Test
    fun ecmaAssertionsCannotBeRepeated() {
        assertSyntaxError("(?=a)*b", 5, "Quantifier cannot follow zero-width assertion", ECMA_FULL)
        assertSyntaxError("(?<=a){2}", 6, "Quantifier cannot follow zero-width assertion", ECMA_FULL)
        assertSyntaxError("\\b?a", 2, "Quantifier cannot follow zero-width assertion", ECMA_FULL)
        assertSyntaxError("^*a", 1, "Quantifier cannot follow zero-width assertion", ECMA_FULL)
    }

    @Test
    fun javaEscapesMustBeKnown() {
        assertSyntaxError("a\\y", 1, "Illegal escape sequence \\y")
        assertSyntaxError("[a\\y]", 2, "Illegal escape sequence \\y")
        assertSyntaxError("\\k", 0, "Illegal escape sequence \\k")
        assertSyntaxError("[\\b]", 1, "\\b is not valid inside a character class")
        assertSyntaxError("[\\R]", 1, "\\R is not valid inside a character class")
        assertSyntaxError("[a\\X]", 2, "\\X is not valid inside a character class")
        assertSyntaxError("[\\G]", 1, "\\G is not valid inside a character class")
        assertSyntaxError("[\\1]", 1, "Illegal escape sequence \\1 in character class")
    }

    @Test
    fun backslashNeedsACharacter() {
        assertSyntaxError("abc\\", 3, "Trailing lone backslash")
        assertSyntaxError("[a\\", 2, "Trailing lone backslash")
        assertSyntaxError("abc\\", 3, "Trailing lone backslash", ECMA_FULL)
    }

    @Test
    fun quoteEndNeedsAStart() {
        assertSyntaxError("a\\Eb", 1, "Unmatched \\E escape")
        assertSyntaxError("[\\E]", 1, "Unmatched \\E escape")
        assertSyntaxError("\\Qa\\E\\E", 5, "Unmatched \\E escape")
    }

    @Test
    fun octalEscapesNeedOctalDigits() {
        assertSyntaxError("\\0", 0, "Incomplete or invalid octal escape \\0")
        assertSyntaxError("\\08", 0, "Incomplete or invalid octal escape \\0")
        assertSyntaxError("\\00", 0, "Legacy octal escape \\0 followed by digit is invalid in ECMA-262", ECMA_FULL)
        assertSyntaxError("\\01", 0, "Legacy octal escape \\0 followed by digit is invalid in ECMA-262", ECMA_FULL)
    }

    @ParameterizedTest
    @ValueSource(strings = ["\\x", "\\x4", "\\xZZ", "\\u004", "\\u"])
    fun fixedHexEscapesNeedAllDigits(pattern: String) {
        assertSyntaxError(pattern, 0, "Incomplete or invalid hexadecimal escape")
        assertSyntaxError(pattern, 0, "Incomplete or invalid hexadecimal escape", ECMA_FULL)
    }

    @Test
    fun bracedHexEscapesNeedDigitsAndAClosingBrace() {
        for (escape in listOf("\\x{", "\\x{}", "\\x{41")) {
            assertSyntaxError(escape, 0, "Unclosed or empty braced hex escape")
            assertSyntaxError(escape.replace('x', 'u'), 0, "Unclosed or empty braced hex escape", ECMA_FULL)
        }
        assertSyntaxError("\\x{4G}", 0, "Invalid hexadecimal digit in braced escape")
        assertSyntaxError("\\u{4G}", 0, "Invalid hexadecimal digit in braced escape", ECMA_FULL)
    }

    /** `FFFFFFFF`, `80000041`, and `100000041` are valid characters in their lowest 32 bits. */
    @ParameterizedTest
    @ValueSource(strings = ["110000", "00000000110000", "FFFFFFFF", "80000041", "100000041"])
    fun bracedHexEscapesMustNameAUnicodeCharacter(digits: String) {
        assertSyntaxError("\\x{$digits}", 0, "Hex escape out of Unicode range")
        assertSyntaxError("[a\\x{$digits}b]", 2, "Hex escape out of Unicode range")
        assertSyntaxError("\\u{$digits}", 0, "Hex escape out of Unicode range", ECMA_FULL)
        assertSyntaxError("[a\\u{$digits}b]", 2, "Hex escape out of Unicode range", ECMA_FULL)
        assertSyntaxError("(?<\\u{$digits}>x)", 3, "Hex escape out of Unicode range", ECMA_FULL)
    }

    @Test
    fun characterNameEscapesMustBeWellFormed() {
        assertSyntaxError("\\N", 0, "Expected '{' after \\N")
        assertSyntaxError("\\N{}", 0, "Unknown or empty \\N{...} character name escape")
        assertSyntaxError("a\\N{NO SUCH NAME}", 1, "Unknown or empty \\N{...} character name escape")
        assertSyntaxError("\\N{SPACE", 0, "Unclosed \\N{...} character name escape")
    }

    @Test
    fun namedReferencesAndBoundariesMustBeClosed() {
        assertSyntaxError("(?<x>a)\\k<x", 7, "Unclosed named backreference \\k<...>")
        assertSyntaxError("a\\b{g", 1, "Unclosed \\b{...} boundary")
        assertSyntaxError("[\\q{ab]", 1, "Unclosed \\q{...} string literal escape", ECMA_FULL)
    }

    @Test
    fun propertiesMustBeKnownAndClosed() {
        assertSyntaxError("\\p", 0, "Expected '{' after \\p")
        assertSyntaxError("\\pL", 0, "Expected '{' after \\p", ECMA_FULL)
        assertSyntaxError("\\p{L", 0, "Unclosed Unicode property escape")
        assertSyntaxError("a\\p{Foo}", 1, "Unknown Unicode property 'Foo'")
        assertSyntaxError("[a\\p{Foo}]", 2, "Unknown Unicode property 'Foo'")
        assertSyntaxError("\\p{}", 0, "Unknown Unicode property ''")
    }

    @Test
    fun characterClassesMustBeClosed() {
        assertSyntaxError("a[bc", 1, "Unclosed character class")
        assertSyntaxError("[a[b]", 0, "Unclosed character class")
        assertSyntaxError("[", 0, "Unclosed character class", ECMA_FULL)
        // A bracket right after the start of a Java class is a literal, so these classes have no end.
        assertSyntaxError("[]", 0, "Unclosed character class")
        assertSyntaxError("[^]", 0, "Unclosed character class")
        // The comment hides the closing bracket.
        assertSyntaxError("(?x)[a #b]", 4, "Unclosed character class")
        assertSyntaxError("(?x)[& #comment]", 4, "Unclosed character class")
    }

    @Test
    fun characterRangesMustAscend() {
        assertSyntaxError("[z-a]", 1, "Reversed character range in character class")
        assertSyntaxError("[bz-a]", 2, "Reversed character range in character class")
        assertSyntaxError("[z-a]", 1, "Reversed character range in character class", ECMA_FULL)
        assertSyntaxError("[a-\\d]", 1, "Character class range cannot end with shorthand class")
        assertSyntaxError("[a-\\p{L}]", 1, "Character class range cannot end with shorthand class")
    }

    @Test
    fun intersectionsNeedAnOperand() {
        assertSyntaxError("[&&]", 1, "Empty intersection in character class")
        assertSyntaxError("[a-&&b]", 1, "Reversed character range in character class")
    }

    /** The unsupported feature comes first in each of these patterns, but a pattern has to be valid before it can be unsupported. */
    @Test
    fun syntaxErrorWinsOverUnsupportedFeature() {
        assertSyntaxError("\\X(", 2, "Unclosed group")
        assertSyntaxError("a++(", 3, "Unclosed group")
        assertSyntaxError("(?>a(", 4, "Unclosed group")
        assertSyntaxError("\\b{g(", 0, "Unclosed \\b{...} boundary")
        assertSyntaxError("(?<x>a)\\k<x>(", 12, "Unclosed group")
        assertSyntaxError("(?:^|a){2}(", 10, "Unclosed group")
        assertSyntaxError("\uD835\uDC00(?<=\\p{L})(", 12, "Unclosed group")
        assertSyntaxError("a(?<=a+b*)(", 10, "Unclosed group")
        assertSyntaxError("\\uD83D(", 6, "Unclosed group")
        assertSyntaxError("[a\\d&&](", 7, "Unclosed group")
        assertSyntaxError("(?x)[& -](", 9, "Unclosed group")
        assertSyntaxError("[\\q{ab}](", 8, "Unclosed group", ECMA_FULL)
        assertSyntaxError("[a--b](", 6, "Unclosed group", ECMA_FULL)
        assertSyntaxError("[[a]--[b]](", 10, "Unclosed group", ECMA_FULL)
    }
}
