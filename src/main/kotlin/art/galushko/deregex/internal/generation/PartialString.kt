package art.galushko.deregex.internal.generation

import art.galushko.deregex.internal.collections.IntBuffer
import art.galushko.deregex.internal.limits.saturatingPlus
import java.util.BitSet

/**
 * The beginning of a generated string, and the states that it leads to. It only grows by characters after which
 * [completions] still has a way to the target length.
 */
internal class PartialString(
    private val context: GenerationContext,
    private val completions: CompletionTable,
) {
    private val automaton = context.automaton
    private val alphabet = context.alphabet
    private val text = StringBuilder(completions.targetLength)
    private val possible = BitSet(alphabet.size)
    private var states: IntArray =
        automaton.initialStates.filter { state -> completions.canComplete(state, completions.targetLength) }.toIntArray()

    /** Units that are missing until the target length. */
    var remaining: Int = completions.targetLength
        private set

    /** Number of completions, as far as the table counts them. */
    fun completionCount(): ULong = countCompletions(states, remaining)

    /** What becomes of the string with one more character of [minterm]. No state is left if it does not fit. */
    fun stepWith(minterm: Int): Step {
        val remainingAfter = remaining - alphabet.widths[minterm]
        val targets = IntBuffer()
        if (remainingAfter >= 0) {
            for (state in states) {
                automaton.forEachTarget(state, minterm, context.workBudget) { target ->
                    if (completions.canComplete(target, remainingAfter)) {
                        targets.add(target)
                    }
                }
            }
        }
        targets.sortDistinct()
        val statesAfter = targets.toArray()
        return Step(minterm, statesAfter, countCompletions(statesAfter, remainingAfter))
    }

    /** The minterms that the next character can have. */
    fun possibleMinterms(): IntArray {
        possible.clear()
        for (state in states) {
            context.workBudget.charge(1L)
            for (edge in automaton.outOffsets[state] until automaton.outOffsets[state + 1]) {
                context.workBudget.charge(1L)
                val minterm = automaton.outMinterms[edge]
                val remainingAfter = remaining - alphabet.widths[minterm]
                if (!possible.get(minterm) && remainingAfter >= 0 && completions.canComplete(automaton.outTargets[edge], remainingAfter)) {
                    possible.set(minterm)
                }
            }
        }
        return possible.stream().toArray()
    }

    /** Appends [codePoint], a character of the minterm of [step]. */
    fun append(codePoint: Int, step: Step) {
        text.appendCodePoint(codePoint)
        remaining -= alphabet.widths[step.minterm]
        states = step.states
    }

    override fun toString(): String = text.toString()

    private fun countCompletions(states: IntArray, remaining: Int): ULong =
        states.fold(0UL) { count, state -> count saturatingPlus completions.countOf(state, remaining) }

    class Step(val minterm: Int, val states: IntArray, val completions: ULong)
}
