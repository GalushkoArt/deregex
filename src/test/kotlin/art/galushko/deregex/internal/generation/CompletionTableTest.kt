package art.galushko.deregex.internal.generation

import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.internal.compiler.AutomatonCompiler
import art.galushko.deregex.internal.compiler.CompiledPattern
import art.galushko.deregex.internal.limits.ByteBudget
import art.galushko.deregex.internal.limits.WorkBudget
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class CompletionTableTest {
    private fun compile(pattern: String): CompiledPattern = AutomatonCompiler.compile(pattern, RegexOptions.DEFAULT)

    private fun tableOf(
        compiled: CompiledPattern,
        targetLength: Int,
        countsStrings: Boolean = true,
        byteBudget: ByteBudget = ByteBudget("p", "tableMemory", 10_000_000),
        workBudget: WorkBudget = WorkBudget("p", 100_000_000),
    ): CompletionTable = CompletionTable(
        compiled.language.automaton,
        compiled.language.alphabet,
        compiled.lengths,
        targetLength,
        countsStrings,
        byteBudget,
        workBudget,
    )

    private fun CompletionTable.countFromStart(compiled: CompiledPattern): ULong =
        compiled.language.automaton.initialStates.fold(0UL) { sum, state -> sum + countOf(state, targetLength) }

    @Test
    fun countsTheStringsOfOneLength() {
        val compiled = compile("(?:[ab]|cc)*")

        // Each length has twice the strings of the length before, and those of the one before that with cc behind them.
        val counts = (0..6).map { length -> tableOf(compiled, length).countFromStart(compiled) }

        assertThat(counts).containsExactly(1UL, 2UL, 5UL, 12UL, 29UL, 70UL, 169UL)
    }

    @Test
    fun countsACharacterAboveFfffAsTwoUnits() {
        val compiled = compile("(?:a|\\x{1F600})*")

        val counts = (0..6).map { length -> tableOf(compiled, length).countFromStart(compiled) }

        assertThat(counts).containsExactly(1UL, 1UL, 2UL, 3UL, 5UL, 8UL, 13UL)
    }

    @Test
    fun countsStopAtTheLargestValue() {
        val compiled = compile("[ab]*")

        assertThat(tableOf(compiled, 63).countFromStart(compiled)).isEqualTo(1UL shl 63)
        assertThat(tableOf(compiled, 64).countFromStart(compiled)).isEqualTo(ULong.MAX_VALUE)
    }

    @Test
    fun leavesOutStatesThatNoPrefixReaches() {
        val compiled = compile("ab")
        val table = tableOf(compiled, 2)
        val automaton = compiled.language.automaton
        val start = automaton.initialStates.single()
        val afterA = automaton.outTargets[automaton.outOffsets[start]]

        assertThat(table.canComplete(start, 2)).isTrue()
        assertThat(table.canComplete(afterA, 1)).isTrue()
        assertThat(table.canComplete(start, 1)).isFalse()
    }

    @Test
    fun onlyTellsWhetherThereIsACompletionWithoutCounts() {
        val compiled = compile("[ab]{3}")
        val table = tableOf(compiled, 3, countsStrings = false)

        assertThat(table.countFromStart(compiled)).isEqualTo(1UL)
    }

    /** A table with room for a third of its rows, so that it has to drop some and compute them again. */
    private fun tightTableOf(compiled: CompiledPattern, targetLength: Int, workBudget: WorkBudget): CompletionTable {
        val allRows = ByteBudget("p", "tableMemory", 10_000_000)
        tableOf(compiled, targetLength, byteBudget = allRows)
        return tableOf(compiled, targetLength, byteBudget = ByteBudget("p", "tableMemory", allRows.usedBytes / 3), workBudget = workBudget)
    }

    @Test
    fun givesTheSameAnswersIfRowsHaveToBeComputedAgain() {
        val compiled = compile("(?:[ab]c?|dd){1,400}")
        val roomy = tableOf(compiled, targetLength = 400)
        val tight = tightTableOf(compiled, targetLength = 400, WorkBudget("p", 100_000_000))

        for (remaining in 400 downTo 0) {
            for (state in 0 until compiled.language.automaton.numStates step 7) {
                assertThat(tight.countOf(state, remaining)).isEqualTo(roomy.countOf(state, remaining))
            }
        }
    }

    @Test
    fun computesARowAtMostTwiceForAGenerator() {
        val compiled = compile("(?:[ab]c?|dd){1,400}")
        val once = WorkBudget("p", 100_000_000)
        tableOf(compiled, targetLength = 400, workBudget = once)
        val budget = WorkBudget("p", 100_000_000)
        val tight = tightTableOf(compiled, targetLength = 400, budget)

        for (remaining in 400 downTo 0) {
            tight.countOf(state = 0, remaining)
        }

        assertThat(budget.used).isGreaterThan(once.used).isLessThanOrEqualTo(2 * once.used)
    }

    @Test
    fun failsIfNotEvenOneBlockFits() {
        val compiled = compile("(?:[ab]c?|dd){1,400}")

        assertThatThrownBy { tableOf(compiled, 400, byteBudget = ByteBudget("p", "tableMemory", 5_000)) }
            .isInstanceOf(RegexLimitExceededException::class.java)
    }
}
