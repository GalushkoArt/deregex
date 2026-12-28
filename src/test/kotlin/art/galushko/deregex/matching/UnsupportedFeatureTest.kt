package art.galushko.deregex.matching

import art.galushko.deregex.CharUniverse
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.testsupport.BOTH_DIALECTS
import art.galushko.deregex.testsupport.ECMA_FULL
import art.galushko.deregex.testsupport.assertUnsupported
import org.junit.jupiter.api.Test

/** Valid constructs that the library reports instead of generating a wrong value. */
class UnsupportedFeatureTest {
    @Test
    fun possessiveQuantifiers() {
        for (options in BOTH_DIALECTS) {
            assertUnsupported("a*+", 2, "possessive quantifier", options)
            assertUnsupported("a++", 2, "possessive quantifier", options)
            assertUnsupported("a?+", 2, "possessive quantifier", options)
            assertUnsupported("a{1,3}+", 6, "possessive quantifier", options)
        }
    }

    @Test
    fun atomicGroups() {
        assertUnsupported("a(?>bc)", 1, "atomic group")
        assertUnsupported("(?>ab)", 0, "atomic group", ECMA_FULL)
        assertUnsupported("(?\\Q\\E>a)", 0, "atomic group")
    }

    @Test
    fun backreferences() {
        for (options in BOTH_DIALECTS) {
            assertUnsupported("(a)\\1", 3, "backreference", options)
            assertUnsupported("(?<x>a)\\k<x>", 7, "named backreference", options)
        }
    }

    @Test
    fun matchPositionAndGraphemeClusters() {
        for (options in BOTH_DIALECTS) {
            assertUnsupported("\\G", 0, "previous match boundary", options)
            assertUnsupported("a\\X", 1, "extended grapheme cluster", options)
        }
    }

    @Test
    fun javaEscapesWithoutASingleCharacter() {
        assertUnsupported("a\\R", 1, "linebreak matcher \\R")
        assertUnsupported("\\b{g}a", 0, "extended word boundary")
    }

    @Test
    fun repeatedAssertionsInJava() {
        assertUnsupported("(?=a)*b", 5, "quantified zero-width assertion")
        assertUnsupported("\\b?a", 2, "quantified zero-width assertion")
        assertUnsupported("^*a", 1, "quantified zero-width assertion")
        assertUnsupported("$+a", 1, "quantified zero-width assertion")
    }

    @Test
    fun perlGroups() {
        assertUnsupported("(?|a|b)", 0, "PCRE group construct")
        assertUnsupported("a(?R)", 1, "PCRE group construct")
        assertUnsupported("(a)(?(1)b|c)", 3, "PCRE group construct")
    }

    @Test
    fun javaFlagsInEcma() {
        assertUnsupported("(?U)\\w", 0, "Java (?U) flag in ECMA-262", ECMA_FULL)
        assertUnsupported("(?d).", 0, "Java (?d) flag in ECMA-262", ECMA_FULL)
        assertUnsupported("(?u)a", 0, "Java (?u) flag in ECMA-262", ECMA_FULL)
        assertUnsupported("a(?-u:a)", 1, "Java (?u) flag in ECMA-262", ECMA_FULL)
    }

    @Test
    fun firstUnsupportedFeatureIsReported() {
        assertUnsupported("\\X\\G", 0, "extended grapheme cluster")
        assertUnsupported("a++(?>b)", 2, "possessive quantifier")
        assertUnsupported("(?<x>a)\\k<x>\\1", 7, "named backreference")
    }

    /** A branch that no character of the universe can enter must not hide what the library cannot handle. */
    @Test
    fun branchOutsideTheUniverseIsStillChecked() {
        val universes = listOf(CharUniverse.ASCII_PRINTABLE, CharUniverse.ASCII, CharUniverse.UNICODE, CharUniverse.ofChars("a"))
        for (universe in universes) {
            val options = ECMA_FULL.toBuilder().charUniverse(universe).build()
            assertUnsupported("^(?:a|[^\\x00-\\x7F](?=bc)bc)$", 18, "lookahead that is not at the start of the input", options)
        }
        assertUnsupported("^(?:a|[^\\x00-\\x7F](?=(?=b)c)c)$", 18, "lookahead that is not at the start of the input", RegexOptions.DEFAULT)
        assertUnsupported("^(?=(?=b)c)[^\\x00-\\x7F]$", 4, "nested lookaround", ECMA_FULL)
    }
}
