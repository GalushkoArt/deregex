package art.galushko.deregex.internal.compiler

import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.limits.ByteBudget
import art.galushko.deregex.internal.parser.AstMemory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** The memory that the stages pay for. What the automata accept is tested through the public API. */
class AutomatonCompilerTest {
    @Test
    fun theSyntaxTreeOfAComplementIsPaidFor() {
        // Each lookahead limits the length, so all of them stay in the tree and none of them becomes an automaton.
        val lookaheads = { count: Int -> (1..count).joinToString("") { max -> "(?=.{0,$max}$)" } }

        val bytesOfLookaheads = bytesNeededFor("^${lookaheads(1_000)}[ab]") - bytesNeededFor("^${lookaheads(1)}[ab]")

        // `(?=.{0,1}$)` is an atom, a repeat, an assertion, and a lookaround around a sequence.
        assertThat(bytesOfLookaheads).isGreaterThan(999 * (4 * AstMemory.NODE_BYTES + AstMemory.LIST_NODE_BYTES))
    }

    @Test
    fun theAutomatonOfALookaheadIsPaidForWhileItIsIntersected() {
        // No character of the body leads into the chain of `c`, so both products have the same size.
        val bytesOfChain = bytesNeededFor("(?=c{1001}|b*$)b{5000}") - bytesNeededFor("(?=c{1}|b*$)b{5000}")

        // Each state of the chain has an edge with a minterm and a target.
        assertThat(bytesOfChain).isGreaterThan(1_000 * 8L)
    }

    /** The smallest budget that the automaton of [pattern] for all of Unicode can be built with. */
    private fun bytesNeededFor(pattern: String): Long {
        var tooFew = 0L
        var enough = 16L * 1_024 * 1_024
        assertThat(fits(pattern, enough)).isTrue()
        while (enough - tooFew > 1) {
            val middle = (tooFew + enough) / 2
            if (fits(pattern, middle)) enough = middle else tooFew = middle
        }
        return enough
    }

    private fun fits(pattern: String, limitBytes: Long): Boolean {
        val options = RegexOptions.builder().maxPatternLength(100_000).maxOutputLength(10_000).build()
        val budget = ByteBudget(pattern, "memory", limitBytes)
        val fits = try {
            AutomatonCompiler.compileFullUnicodeDfa(CompileContext(pattern, options, automatonBudget = budget))
            true
        } catch (expected: RegexLimitExceededException) {
            assertThat(expected.limitName).isEqualTo("memory")
            false
        }
        assertThat(budget.usedBytes).describedAs("bytes that were not returned").isZero()
        return fits
    }
}
