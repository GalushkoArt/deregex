package art.galushko.deregex.internal.automaton

import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.internal.limits.ByteBudget
import art.galushko.deregex.internal.limits.WorkBudget
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class ReachableLengthsTest {
    @Test
    fun theLengthsOfAFiniteSetAreFoundOneByOne() {
        val lengths = lengthsOf("a{2}|a{5}", maxLength = 20)

        assertThat((0..20).filter { length -> length in lengths }).containsExactly(2, 5)
    }

    @Test
    fun aLoopGoesOnUpToTheGreatestLength() {
        assertThat((0..12).filter { length -> length in lengthsOf("a{3,}", maxLength = 10) }).containsExactlyElementsOf(3..10)
    }

    @Test
    fun aLoopOfTwoCharactersSkipsEveryOtherLength() {
        assertThat((0..12).filter { length -> length in lengthsOf("a(?:ab)*", maxLength = 10) }).containsExactly(1, 3, 5, 7, 9)
    }

    @Test
    fun loopsOfDifferentLengthsAreCombined() {
        assertThat((0..12).filter { length -> length in lengthsOf("(?:a{3}|a{5})*", maxLength = 12) })
            .containsExactly(0, 3, 5, 6, 8, 9, 10, 11, 12)
    }

    @Test
    fun charactersAboveFFFFHaveLengthTwo() {
        assertThat((0..6).filter { length -> length in lengthsOf("a?$EMOJI+", maxLength = 6) }).containsExactly(2, 3, 4, 5, 6)
        assertThat((0..6).filter { length -> length in lengthsOf("$EMOJI+", maxLength = 6) }).containsExactly(2, 4, 6)
    }

    @Test
    fun theFirstAndTheLastLengthAreSearchedInARange() {
        val lengths = lengthsOf("a{2}|a{5}", maxLength = 20)

        assertThat(lengths.firstIn(3..9)).isEqualTo(5)
        assertThat(lengths.lastIn(0..4)).isEqualTo(2)
        assertThat(lengths.firstIn(6..9)).isNull()
        assertThat(lengths.lastIn(0..1)).isNull()
        assertThat(lengths.firstIn(IntRange.EMPTY)).isNull()
    }

    @Test
    fun eachStateKnowsThePrefixesThatLeadToIt() {
        val lengths = lengthsOf("ab*", maxLength = 5)

        assertThat((0..5).filter { length -> lengths.mayReach(state = 0, length) }).containsExactly(0)
        assertThat((0..5).filter { length -> lengths.mayReach(state = 1, length) }).containsExactly(1)
        assertThat((0..5).filter { length -> lengths.mayReach(state = 2, length) }).containsExactly(2, 3, 4, 5)
    }

    @Test
    fun anAutomatonThatAcceptsNothingHasNoLengths() {
        assertThat(lengthsOf("[^\\x00-\\x{10FFFF}]", maxLength = 5).firstIn(0..5)).isNull()
    }

    @Test
    fun theMemoryIsLimited() {
        assertThatThrownBy { lengthsOf("a{100}", maxLength = 100, maxBytes = 500L) }
            .isInstanceOfSatisfying(RegexLimitExceededException::class.java) { e -> assertThat(e.limitName).isEqualTo("reachabilityMemory") }
    }

    private fun lengthsOf(pattern: String, maxLength: Int, maxBytes: Long = 1_000_000L): ReachableLengths {
        val small = SmallPattern(pattern, domain = "ab$EMOJI")
        val byteBudget = ByteBudget(pattern, "reachabilityMemory", maxBytes)
        return ReachableLengths.of(small.compileWithGlushkov(), small.alphabet, maxLength, byteBudget, WorkBudget(pattern, limit = 1_000_000L))
    }

    private companion object {
        const val EMOJI: String = "\uD83D\uDE00"
    }
}
