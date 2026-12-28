package art.galushko.deregex.internal.normalizer

import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.charset.CodePointRangeSet
import art.galushko.deregex.internal.limits.WorkBudget
import art.galushko.deregex.internal.parser.RegexAst
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

/** Only the budget shows that comparing two lookarounds takes work, so this test looks at it directly. */
class LookaroundSetTest {
    @Test
    fun lookaroundsAreEqualIfTheirCharactersAre() {
        val lookarounds = LookaroundSet(contextWith(WorkBudget("", 1_000_000L)))

        assertThat(lookarounds.add(lookahead(everySecondCharacter()))).isTrue()
        assertThat(lookarounds.add(lookahead(everySecondCharacter()))).isFalse()
        assertThat(lookarounds.add(lookahead(CodePointRangeSet.ofRange('a'.code, 'b'.code)))).isTrue()
        assertThat(lookarounds.add(lookahead(everySecondCharacter(), positive = false))).isTrue()
    }

    /** Without this, a pattern with many large classes could run far longer than its budget allows. */
    @Test
    fun comparingCharactersTakesAStepForEachRange() {
        val shared = everySecondCharacter()

        assertThat(stepsToCompare(shared, everySecondCharacter())).isEqualTo(stepsToCompare(shared, shared) + RANGES)
    }

    @Test
    fun comparingCharactersStopsAtTheLimit() {
        val lookarounds = LookaroundSet(contextWith(WorkBudget("", RANGES.toLong())))
        lookarounds.add(lookahead(everySecondCharacter()))

        assertThatThrownBy { lookarounds.add(lookahead(everySecondCharacter())) }
            .isInstanceOfSatisfying(RegexLimitExceededException::class.java) { error -> assertThat(error.limitName).isEqualTo("workSteps") }
    }

    private companion object {
        private const val RANGES: Int = 1_000

        private fun contextWith(workBudget: WorkBudget): CompileContext = CompileContext("", RegexOptions.DEFAULT, workBudget = workBudget)

        /** A new set each time, with one range for each character. */
        private fun everySecondCharacter(): CodePointRangeSet = CodePointRangeSet.ofPackedRanges(IntArray(2 * RANGES) { i -> 2 * (i / 2) })

        private fun lookahead(characters: CodePointRangeSet, positive: Boolean = true): PinnedLookaround =
            PinnedLookaround(RegexAst.CharAtom(characters, characters, startIndex = 0), positive, lookahead = true)

        private fun stepsToCompare(first: CodePointRangeSet, second: CodePointRangeSet): Long {
            val workBudget = WorkBudget("", 1_000_000L)
            val lookarounds = LookaroundSet(contextWith(workBudget))

            lookarounds.add(lookahead(first))
            lookarounds.add(lookahead(second))
            return workBudget.used
        }
    }
}
