package art.galushko.deregex.internal.automaton

import art.galushko.deregex.RegexOptions
import art.galushko.deregex.internal.charset.BuiltInCharClasses
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class AssertionNeedsTest {
    @Test
    fun aPatternWithoutAssertionsNeedsNothing() {
        val needs = needsOf("a(?:b|c)*")

        assertThat(needs.hasAssertions).isFalse()
        assertThat(needs.predicates).isEmpty()
    }

    @Test
    fun assertionsAreFoundInEveryPartOfThePattern() {
        for (pattern in listOf("a^", "(?:a|b$)", "(?:a\\b)*", "(?:a(?=b)){2}")) {
            assertThat(needsOf(pattern).hasAssertions).describedAs(pattern).isTrue()
        }
    }

    @Test
    fun theStartOfTheInputSplitsNoCharacters() {
        val needs = needsOf("^\\A")

        assertThat(needs.start).isTrue()
        assertThat(needs.setsBefore).isEmpty()
        assertThat(needs.predicates).isEmpty()
    }

    @Test
    fun lookaroundsAskForTheirOwnSet() {
        val lookahead = needsOf("(?=[ab])")
        val lookbehind = needsOf("(?<![ab])")

        assertThat(lookahead.predicates).containsExactly(charSet("ab"))
        assertThat(lookahead.setsBefore).isEmpty()
        assertThat(lookbehind.predicates).containsExactly(charSet("ab"))
        assertThat(lookbehind.setsBefore).containsExactly(charSet("ab"))
    }

    @Test
    fun inJavaAssertionsAboutLinesLookAtLineTerminators() {
        val lineSets = arrayOf(charSet("\n"), charSet("\r"), BuiltInCharClasses.JAVA_LINE_TERMS)

        for (pattern in listOf("a$", "a\\Z", "(?m)a$", "(?m)^a")) {
            assertThat(needsOf(pattern).predicates).describedAs(pattern).containsExactlyInAnyOrder(*lineSets)
        }
        for (pattern in listOf("(?d)a$", "(?d)a\\Z", "(?md)a$", "(?md)^a")) {
            assertThat(needsOf(pattern).predicates).describedAs(pattern).containsExactly(charSet("\n"))
        }
    }

    @Test
    fun theVeryEndOfTheInputSplitsNoCharacters() {
        assertThat(needsOf("a\\z").predicates).isEmpty()
        assertThat(needsOf("a\\z", RegexOptions.ECMA_262).predicates).isEmpty()
    }

    @Test
    fun inEcmaOnlyMultilineAssertionsLookAtLineTerminators() {
        assertThat(needsOf("a$", RegexOptions.ECMA_262).predicates).isEmpty()
        assertThat(needsOf("(?:a|\\b)", RegexOptions.ECMA_262).predicates).containsExactly(BuiltInCharClasses.ASCII_WORD)
    }

    private fun needsOf(pattern: String, options: RegexOptions = RegexOptions.DEFAULT): AssertionNeeds =
        SmallPattern(pattern, domain = "ab", options).needs
}
