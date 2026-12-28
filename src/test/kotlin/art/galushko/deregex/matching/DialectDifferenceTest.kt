package art.galushko.deregex.matching

import art.galushko.deregex.RegexOptions
import art.galushko.deregex.testsupport.ECMA_FULL
import art.galushko.deregex.testsupport.assertGenerates
import art.galushko.deregex.testsupport.assertGeneratesCharacters
import art.galushko.deregex.testsupport.assertMatchesNothing
import art.galushko.deregex.testsupport.assertSyntaxError
import art.galushko.deregex.testsupport.over
import org.junit.jupiter.api.Test

/** Patterns that mean one thing in Java and another in ECMA. The classes for each construct have the details. */
class DialectDifferenceTest {
    @Test
    fun multilineCaretAtTheEndOfTheText() {
        assertMatchesNothing("(?m)^")
        assertGenerates("(?m)^", "", options = ECMA_FULL)
        assertMatchesNothing("(?m)\\n^")
        assertGenerates("(?m)\\n^", "\n", options = ECMA_FULL)
    }

    /** Java treats a carriage return and a line feed as one line terminator. */
    @Test
    fun multilineAnchorsBetweenCarriageReturnAndLineFeed() {
        for (pattern in listOf("(?m)\\r^\\n", "(?m)\\r$\\n")) {
            assertMatchesNothing(pattern)
            assertGenerates(pattern, "\r\n", options = ECMA_FULL)
        }
    }

    @Test
    fun dollarBeforeALineTerminatorAtTheEnd() {
        assertGenerates("a$\\n", "a\n")
        assertMatchesNothing("a$\\n", ECMA_FULL)
    }

    @Test
    fun dotAndTheNextLineCharacter() {
        assertGeneratesCharacters(".", "a", RegexOptions.DEFAULT.over("a\n\u0085"))
        assertGeneratesCharacters(".", "a\u0085", ECMA_FULL.over("a\n\u0085"))
    }

    @Test
    fun escapesThatAreLettersInEcma() {
        assertGenerates("\\Qa.\\E", "a.")
        assertGenerates("\\Qa\\E", "QaE", options = ECMA_FULL)
        assertGenerates("\\a\\e", "\u0007\u001B")
        assertGenerates("\\a\\e", "ae", options = ECMA_FULL)
    }

    @Test
    fun verticalTabOrVerticalWhitespace() {
        assertGeneratesCharacters("\\v", "\n\r\u000C\u000B\u2028\u2029\u0085")
        assertGenerates("\\v", "\u000B", options = ECMA_FULL)
    }

    @Test
    fun controlEscapeOfASmallLetter() {
        assertGenerates("\\ca", "!")
        assertGenerates("\\ca", "\u0001", options = ECMA_FULL)
    }

    @Test
    fun bracedHexEscape() {
        assertGenerates("\\x{41}", "A")
        assertSyntaxError("\\u{41}", 0, "\\u{...} is not valid in Java dialect")
        assertGenerates("\\u{41}", "A", options = ECMA_FULL)
        assertSyntaxError("\\x{41}", 0, "\\x{...} is not valid in ECMA-262 dialect", ECMA_FULL)
    }

    @Test
    fun ampersandsInAClass() {
        assertMatchesNothing("[a&&b]")
        assertGeneratesCharacters("[a&&b]", "ab&", ECMA_FULL)
    }

    @Test
    fun closingBracketAtTheStartOfAClass() {
        assertGeneratesCharacters("[]a]", "a]")
        assertMatchesNothing("[]a]", ECMA_FULL)
    }

    @Test
    fun caseInsensitiveLettersOutsideAscii() {
        assertGenerates("(?i)\u00E9", "\u00E9")
        assertGenerates("(?i)\u00E9", "\u00E9", "\u00C9", options = ECMA_FULL)
    }

    @Test
    fun sameNameForGroupsInDifferentAlternatives() {
        assertSyntaxError("(?<x>a)|(?<x>b)", 8, "Duplicate named capturing group 'x'")
        assertGenerates("(?<x>a)|(?<x>b)", "a", "b", options = ECMA_FULL)
    }
}
