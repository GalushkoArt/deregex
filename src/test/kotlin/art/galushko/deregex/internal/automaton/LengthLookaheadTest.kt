package art.galushko.deregex.internal.automaton

import art.galushko.deregex.RegexDialect
import art.galushko.deregex.internal.charset.BuiltInCharClasses
import art.galushko.deregex.internal.charset.CodePointRangeSet
import art.galushko.deregex.internal.normalizer.PinnedLookaround
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class LengthLookaheadTest {
    @Test
    fun aRepeatedSetUpToTheEndOfTheInputIsAConditionOnTheLength() {
        val lookahead = lengthLookahead("[ab]{8,20}\\z")

        assertThat(lookahead?.characters).isEqualTo(charSet("ab"))
        assertThat(lookahead?.count).isEqualTo(8..20)
        assertThat(lookahead?.finalTerminators).isEqualTo(CodePointRangeSet.EMPTY)
    }

    @Test
    fun theLengthCanBeOpenOrFixed() {
        assertThat(lengthLookahead("a{3,}\\z")?.count).isEqualTo(3..Int.MAX_VALUE)
        assertThat(lengthLookahead("a\\z")?.count).isEqualTo(1..1)
    }

    @Test
    fun aDollarAllowsAFinalLineTerminatorInJavaButNotInEcma() {
        assertThat(lengthLookahead("a*$")?.finalTerminators).isEqualTo(BuiltInCharClasses.JAVA_LINE_TERMS)
        assertThat(lengthLookahead("(?d)a*$")?.finalTerminators).isEqualTo(charSet("\n"))
        assertThat(lengthLookahead("a*$", RegexDialect.ECMA_262)?.finalTerminators).isEqualTo(CodePointRangeSet.EMPTY)
    }

    @Test
    fun anUpperCaseZAllowsAFinalLineTerminatorInBothDialects() {
        for (dialect in RegexDialect.entries) {
            assertThat(lengthLookahead("a*\\Z", dialect)?.finalTerminators).isEqualTo(BuiltInCharClasses.JAVA_LINE_TERMS)
        }
    }

    @Test
    fun anAnchorAtTheStartIsNoObstacle() {
        assertThat(lengthLookahead("^a{2}$")?.count).isEqualTo(2..2)
    }

    @Test
    fun otherFormsAreNoConditionOnTheLength() {
        for (pattern in listOf("a{3}", "ab$", "(?:ab)*$", "$", "", "a*\$b", "(?m)a*$")) {
            assertThat(lengthLookahead(pattern)).describedAs(pattern).isNull()
        }
        assertThat(lengthLookahead("a*$", positive = false)).isNull()
        assertThat(lengthLookahead("a*$", lookahead = false)).isNull()
    }

    private fun lengthLookahead(
        pattern: String,
        dialect: RegexDialect = RegexDialect.JAVA,
        positive: Boolean = true,
        lookahead: Boolean = true,
    ): LengthLookahead? = LengthLookahead.of(PinnedLookaround(SmallPattern(pattern, domain = "ab").body, positive, lookahead), dialect)
}
