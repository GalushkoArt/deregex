package art.galushko.deregex.internal.generation

import art.galushko.deregex.internal.limits.saturatingPlus
import art.galushko.deregex.internal.limits.saturatingTimes

/**
 * Finds the string at an index without generating the ones before it. It counts strings by length to find the length,
 * and then by first character, second character, and so on. This needs an automaton that is not ambiguous.
 */
internal class ShortlexUnranker(private val context: GenerationContext) {
    private val automaton = context.automaton
    private val alphabet = context.alphabet

    /** The string at [index], or `null` if there are not that many. */
    fun stringAt(index: Long): String? {
        val shortest = context.compiled.lengths.firstIn(context.lengths) ?: return null
        val place = if (index == 0L) Place(shortest, rank = 0UL) else findPlace(index.toULong())
        return when {
            place == null -> null
            place.length == 0 -> ""
            else -> stringAt(place.rank, context.completions(place.length, countsStrings = place.rank > 0UL))
        }
    }

    /** The string at [rank] among those of the length for which [completions] was made. */
    fun stringAt(rank: ULong, completions: CompletionTable): String {
        val text = PartialString(context, completions)
        val steps = arrayOfNulls<PartialString.Step>(alphabet.size)
        var rest = rank
        while (text.remaining > 0) {
            steps.fill(null)
            rest = appendNext(text, rest, steps)
        }
        return text.toString()
    }

    /** Appends the character that the string at [rank] continues with, and returns the rank among its completions. */
    private fun appendNext(text: PartialString, rank: ULong, steps: Array<PartialString.Step?>): ULong {
        var rest = rank
        for (segment in alphabet.orderingSegments) {
            context.workBudget.charge(1L)
            val step = steps[segment.mintermId] ?: text.stepWith(segment.mintermId).also { steps[segment.mintermId] = it }
            val inSegment = segment.count.toULong() saturatingTimes step.completions
            if (rest < inSegment) {
                text.append(segment.startCodePoint + (rest / step.completions).toInt(), step)
                return rest % step.completions
            }
            rest -= inSegment
        }
        error("No character continues the string with ${text.remaining} units left")
    }

    /** Counts the strings of one length after another, up to the length that contains [index]. */
    private fun findPlace(index: ULong): Place? {
        val byteBudget = context.countingBudget()
        // The counts for one and two units ahead. A character of two units leads to the second.
        var next = StateCounts.Accumulator(automaton.numStates, keepsCounts = true, byteBudget)
        var afterNext = StateCounts.Accumulator(automaton.numStates, keepsCounts = true, byteBudget)
        automaton.initialStates.forEach { state -> next.add(state, 1UL) }
        var rest = index
        for (length in 0..context.lengths.last) {
            val counts = next.take()
            next = afterNext.also { afterNext = next }
            if (length in context.lengths) {
                val strings = countAccepted(counts)
                if (rest < strings) {
                    return Place(length, rest)
                }
                rest -= strings
            }
            addTargets(counts, next, afterNext)
            if (next.size == 0 && afterNext.size == 0) {
                return null
            }
        }
        return null
    }

    private fun addTargets(counts: StateCounts, next: StateCounts.Accumulator, afterNext: StateCounts.Accumulator) {
        for (i in 0 until counts.size) {
            val state = counts.states[i]
            context.workBudget.charge(1L)
            for (edge in automaton.outOffsets[state] until automaton.outOffsets[state + 1]) {
                context.workBudget.charge(1L)
                val minterm = automaton.outMinterms[edge]
                val reached = if (alphabet.widths[minterm] == 1) next else afterNext
                reached.add(automaton.outTargets[edge], counts.countAt(i) saturatingTimes alphabet.sizes[minterm].toULong())
            }
        }
    }

    private fun countAccepted(counts: StateCounts): ULong {
        var strings = 0UL
        for (i in 0 until counts.size) {
            if (automaton.accepting[counts.states[i]]) {
                strings = strings saturatingPlus counts.countAt(i)
            }
        }
        return strings
    }

    /** Place of a string in the generation order: its length, and its rank among the strings of that length. */
    private class Place(val length: Int, val rank: ULong)
}
