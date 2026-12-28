package art.galushko.deregex.matching

import art.galushko.deregex.Deregex
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.testsupport.BOTH_DIALECTS
import art.galushko.deregex.testsupport.ECMA_FULL
import art.galushko.deregex.testsupport.assertEndsSoon
import art.galushko.deregex.testsupport.assertGenerates
import art.galushko.deregex.testsupport.assertSyntaxError
import art.galushko.deregex.testsupport.over
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

/** Plain, named, and flag groups. */
class GroupTest {
    @Test
    fun branchesOfAnAlternationAreMerged() {
        for (options in BOTH_DIALECTS) {
            assertGenerates("b|a|ab|a", "a", "b", "ab", options = options)
            assertGenerates("(a|a)|[ab]|a", "a", "b", options = options)
        }
    }

    @Test
    fun emptyBranchMatchesTheEmptyString() {
        for (options in BOTH_DIALECTS) {
            assertGenerates("(|a)", "", "a", options = options)
            assertGenerates("(a|)", "", "a", options = options)
            assertGenerates("a||b", "", "a", "b", options = options)
            assertGenerates("()", "", options = options)
        }
    }

    @Test
    fun groupsAreTransparent() {
        for (options in BOTH_DIALECTS) {
            assertGenerates("(?:ab)(?<tag>cd)", "abcd", options = options)
            assertGenerates("((a)(?:b|(c)))", "ab", "ac", options = options)
        }
        // Repeats of exactly one are resolved together with the groups around them.
        assertGenerates("((ab){1,1}(?:cd|ef){1,1}){1,1}", "abcd", "abef")
        assertGenerates("((a|b){1,1}|(c|d){1,1}){1,1}", "a", "b", "c", "d")
    }

    @Test
    fun javaGroupNamesAreAsciiLettersAndDigits() {
        assertGenerates("(?<n1>a)(?<N1>b)", "ab")
        for (name in listOf("1a", "_a", "a_b", "a-b", "\u00E9")) {
            assertSyntaxError("(?<$name>x)", 0, "Invalid character in named capturing group")
        }
    }

    @Test
    fun ecmaGroupNamesAreIdentifiers() {
        assertGenerates("(?<_a>x)(?<\$b>y)(?<\u00E9>z)", "xyz", options = ECMA_FULL)
        assertGenerates("(?<a\u200D>x)", "x", options = ECMA_FULL)
        for (name in listOf("1a", "a-b", "a\u200B")) {
            assertSyntaxError("(?<$name>x)", 0, "Invalid character in named capturing group", ECMA_FULL)
        }
    }

    @Test
    fun ecmaGroupNamesMayUseUnicodeEscapes() {
        for (name in listOf("\\u0061b", "\\u{61}b", "\\u{0000000061}", "\\uD800\\uDC00", "\\u{10000}")) {
            assertGenerates("(?<$name>x)", "x", options = ECMA_FULL)
        }
        assertGenerates("(?<a\\u0062>x)|(?<ab>y)", "x", "y", options = ECMA_FULL)
        assertSyntaxError("(?<a\\u0062>x)(?<ab>y)", 13, "Duplicate named capturing group 'ab'", ECMA_FULL)
        assertSyntaxError("(?<\\u0031a>x)", 0, "Invalid character in named capturing group", ECMA_FULL)
        assertSyntaxError("(?<\\u006>x)", 3, "Incomplete or invalid hexadecimal escape", ECMA_FULL)
        assertSyntaxError("(?<\\x61>x)", 0, "Invalid escape in named capturing group", ECMA_FULL)
    }

    @Test
    fun javaGroupNameIsUniqueInThePattern() {
        assertSyntaxError("(?<x>a)(?<x>b)", 7, "Duplicate named capturing group 'x'")
        assertSyntaxError("(?<x>a)|(?<x>b)", 8, "Duplicate named capturing group 'x'")
        assertSyntaxError("(?x)(?<n a>x)(?<na>y)", 13, "Duplicate named capturing group 'na'")
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "(?<x>a)|(?<x>b)|(?<x>c)|d",
            "((?<x>a)|(?<y>b))|((?<y>c)|(?<x>d))",
            "(?:(?<x>a)|(?:(?<y>b)|(?<x>c)))|(?<x>d)",
            "((?<x>a)|(?<x>b))|(?<x>c)|d",
            "(?<x>a)|(?<y>b)|(?<x>c)|(?:(?<y>d)|(?<x>d))",
        ],
    )
    fun ecmaGroupNameMayRepeatInDifferentBranches(pattern: String) {
        assertGenerates(pattern, "a", "b", "c", "d", options = ECMA_FULL)
    }

    @Test
    fun ecmaGroupNameMayRepeatBeforeAnotherGroup() {
        assertGenerates("(?:(?<x>a)|(?<x>b))(?<y>c)", "ac", "bc", options = ECMA_FULL)
        assertGenerates("((?<x>a)|b)(?<y>c)|(?<x>d)", "d", "ac", "bc", options = ECMA_FULL)
        assertGenerates("(?<x>a)(?:(?<y>b)|(?<z>c))", "ab", "ac", options = ECMA_FULL)
    }

    @ParameterizedTest
    @CsvSource(
        "(?<x>a)(?<x>b),x,7",
        "(?<x>(?<x>a)),x,5",
        "(?<x>a|(?<x>b)),x,7",
        "((?<x>a)|(?<x>b))(?<x>c),x,17",
        "((?<x>a)|b)(?<x>c),x,11",
        "((?<x>a)|(?<y>b))(?<x>c),x,17",
        "((?<x>a)|(?<y>b))(?<y>c),y,17",
        "(?<x>a)(?:(?<y>b)|(?<x>c)),x,18",
        "(?:(?<x>a)|(?:(?<y>b)|(?<x>c)))(?<x>d),x,31",
        "((?<x>a)|(?<y>b)|(?<z>c))(?<x>d),x,25",
        "((?<x>a)|(?<y>b)|(?<z>c))(?<y>d),y,25",
        "((?<x>a)|(?<y>b)|(?<z>c))(?<z>d),z,25",
        "(?<n>b)a|c(?<m>d)(?<m>e),m,17",
    )
    fun ecmaGroupNameCannotRepeatInOneBranch(pattern: String, name: String, index: Int) {
        assertSyntaxError(pattern, index, "Duplicate named capturing group '$name'", ECMA_FULL)
    }

    /** Each name is checked against the names of all other branches, which must not take quadratic time. */
    @Test
    fun manyGroupNames() {
        for (options in BOTH_DIALECTS.map { options -> options.toBuilder().maxPatternLength(1_048_576).build() }) {
            val branches = (0 until 20_000).joinToString("|") { i -> "(?<g$i>a)" }
            val sequence = (0 until 20_000).joinToString("") { i -> "(?<g$i>)" }

            assertEndsSoon {
                // The JDK cannot compile that many branches, so only the library reads these patterns.
                assertThat(Deregex.compile(branches, options).values().toList()).containsExactly("a")
                assertThat(Deregex.compile(sequence + "a", options).values().toList()).containsExactly("a")
                assertSyntaxError("$sequence(?<g0>a)", sequence.length, "Duplicate named capturing group 'g0'", options)
            }
        }
    }

    @Test
    fun flagGroupAppliesToItsContent() {
        for (options in BOTH_DIALECTS) {
            assertGenerates("(?i:a)b", "ab", "Ab", options = options)
            assertGenerates("(?i:a)(?-i:A)", "aA", "AA", options = options)
            assertGenerates("(?i:a(?-i:b))", "ab", "Ab", options = options)
        }
    }

    /** The flag holds up to the end of the surrounding group, across the branches that follow. */
    @Test
    fun flagDirectiveAppliesToTheRestOfItsGroup() {
        for (options in BOTH_DIALECTS) {
            assertGenerates("(a(?i)b)c", "abc", "aBc", options = options)
            assertGenerates("a(?i)|b", "a", "b", "B", options = options)
        }
    }

    @Test
    fun dotAllFlagIncludesLineBreaks() {
        for (options in BOTH_DIALECTS) {
            assertGenerates(".", "a", options = options.over("a\n"))
            assertGenerates("(?s).", "a", "\n", options = options.over("a\n"))
            assertGenerates("(?s:.)(?-s:.)", "aa", "\na", options = options.over("a\n"))
        }
    }

    @Test
    fun emptyFlagGroups() {
        assertGenerates("(?)a", "a")
        assertGenerates("(?-)a", "a")
        assertGenerates("(?-:a)", "a")
        assertSyntaxError("(?)a", 0, "Empty inline flag directive", ECMA_FULL)
        assertSyntaxError("(?-)a", 0, "Empty inline flag directive", ECMA_FULL)
        assertSyntaxError("(?-:a)", 0, "Empty negated inline flag group", ECMA_FULL)
    }

    @Test
    fun ecmaFlagMayNotRepeat() {
        assertSyntaxError("(?ii:a)", 0, "Repeated inline flag 'i'", ECMA_FULL)
        assertSyntaxError("b(?i-i:a)", 1, "Repeated inline flag 'i'", ECMA_FULL)
        assertSyntaxError("(?-mm:a)", 0, "Repeated inline flag 'm'", ECMA_FULL)
        assertGenerates("(?i-m:a)", "a", "A", options = ECMA_FULL)
        assertGenerates("(?ii-i:a)", "a")
    }

    @ParameterizedTest
    @ValueSource(strings = ["(?\\Q\\E=a)a", "(?\\Q\\E!b)a", "(?\\Q\\E:a)", "(?\\Q\\E<n>a)", "(?<\\Q\\En>a)"])
    fun javaGroupHeaderMayContainAnEmptyQuote(pattern: String) {
        assertGenerates(pattern, "a", options = RegexOptions.DEFAULT)
    }
}
