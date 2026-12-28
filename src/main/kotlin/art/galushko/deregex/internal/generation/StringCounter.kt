package art.galushko.deregex.internal.generation

import art.galushko.deregex.Cardinality
import art.galushko.deregex.CardinalityUnknownReason
import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.internal.collections.IntBuffer
import java.math.BigInteger

/** Counts the strings that can be generated. Each of them has exactly one path in an unambiguous automaton. */
internal class StringCounter(private val context: GenerationContext) {
    private val automaton = context.automaton
    private val alphabet = context.alphabet
    private val byteBudget = context.countingBudget()

    /** What [forEachTarget] adds up: the characters to each target, with one and with two units, and the targets that have any. */
    private val charactersTo = IntArray(automaton.numStates * 2)
    private val reached = IntBuffer()

    fun countStrings(): Cardinality {
        if (context.compiled.lengths.firstIn(context.lengths) == null) {
            return Cardinality.Exact(BigInteger.ZERO)
        }
        if (context.compiled.language.isAmbiguous) {
            return Cardinality.Unknown(CardinalityUnknownReason.STATE_LIMIT_EXCEEDED)
        }
        return try {
            val strings = byteBudget.scoped { countWithoutLengths() } ?: countByLength()
            if (strings == TOO_MANY) Cardinality.ExceedsLimit(TOO_MANY.bitLength()) else Cardinality.Exact(strings)
        } catch (expected: RegexLimitExceededException) {
            Cardinality.Unknown(CardinalityUnknownReason.WORK_LIMIT_EXCEEDED)
        }
    }

    /**
     * Counts the paths of an automaton without cycles in one pass. Returns `null` if there is a cycle, or if some
     * path has a length outside the wanted range.
     */
    private fun countWithoutLengths(): BigInteger? {
        val order = automaton.topologicalOrder() ?: return null
        val shortest = IntArray(automaton.numStates) { Int.MAX_VALUE }
        val longest = IntArray(automaton.numStates)
        val counts = Counts()
        for (state in automaton.initialStates) {
            shortest[state] = 0
            counts.add(state, BigInteger.ONE, 1)
        }
        var strings = BigInteger.ZERO
        for (state in order) {
            val count = counts.remove(state) ?: continue
            context.workBudget.charge(1L)
            if (automaton.accepting[state]) {
                if (shortest[state] < context.lengths.first || longest[state] > context.lengths.last) {
                    return null
                }
                strings = addProduct(strings, count, 1)
            }
            forEachTarget(state) { target, characters, width ->
                counts.add(target, count, characters)
                shortest[target] = minOf(shortest[target], shortest[state] + width)
                longest[target] = maxOf(longest[target], longest[state] + width)
            }
        }
        return strings
    }

    /** Counts the paths of one length after another. */
    private fun countByLength(): BigInteger {
        // The counts for one and two units ahead. A character of two units leads to the second.
        var next = Counts()
        var afterNext = Counts()
        automaton.initialStates.forEach { state -> next.add(state, BigInteger.ONE, 1) }
        var strings = BigInteger.ZERO
        for (length in 0..context.lengths.last) {
            val counts = next
            next = afterNext
            afterNext = Counts()
            counts.forEach { state, count ->
                context.workBudget.charge(1L)
                if (length >= context.lengths.first && automaton.accepting[state]) {
                    strings = addProduct(strings, count, 1)
                }
                forEachTarget(state) { target, characters, width ->
                    if (length + width <= context.lengths.last) {
                        (if (width == 1) next else afterNext).add(target, count, characters)
                    }
                }
            }
            counts.release()
            if (strings == TOO_MANY || (next.isEmpty && afterNext.isEmpty)) {
                break
            }
        }
        return strings
    }

    /**
     * Runs [action] for every target of [state], with the number and the width of the characters that lead there. Often many
     * edges lead to the same target, and it is much faster to add up their characters than to multiply large counts by each.
     */
    private inline fun forEachTarget(state: Int, action: (Int, Int, Int) -> Unit) {
        for (edge in automaton.outOffsets[state] until automaton.outOffsets[state + 1]) {
            context.workBudget.charge(1L)
            val minterm = automaton.outMinterms[edge]
            val slot = automaton.outTargets[edge] * 2 + alphabet.widths[minterm] - 1
            if (charactersTo[slot] == 0) {
                reached.add(slot)
            }
            charactersTo[slot] += alphabet.sizes[minterm]
        }
        for (i in 0 until reached.size) {
            val slot = reached.getAt(i)
            val characters = charactersTo[slot]
            charactersTo[slot] = 0
            action(slot / 2, characters, slot % 2 + 1)
        }
        reached.clear()
    }

    /** [sum] plus [count] times [factor], but at most [TOO_MANY]. This costs as many steps as the size of the numbers demands. */
    private fun addProduct(sum: BigInteger, count: BigInteger, factor: Int): BigInteger {
        if (sum == TOO_MANY || count == TOO_MANY) {
            return TOO_MANY
        }
        context.workBudget.charge((maxOf(sum.bitLength(), count.bitLength()) / BITS_PER_STEP).toLong())
        val product = if (factor == 1) count else count.multiply(BigInteger.valueOf(factor.toLong()))
        return sum.add(product).min(TOO_MANY)
    }

    /** Number of strings for each state that has any, charged to [byteBudget]. */
    private inner class Counts {
        private val byState = HashMap<Int, BigInteger>()

        val isEmpty: Boolean
            get() = byState.isEmpty()

        /** Adds the strings that [characters] make of each of [count] strings. */
        fun add(state: Int, count: BigInteger, characters: Int) {
            val old = byState[state]
            val sum = addProduct(old ?: BigInteger.ZERO, count, characters)
            byteBudget.reserve(bytesOf(sum))
            old?.let { byteBudget.release(bytesOf(old)) }
            byState[state] = sum
        }

        fun remove(state: Int): BigInteger? = byState.remove(state)?.also { count -> byteBudget.release(bytesOf(count)) }

        inline fun forEach(action: (Int, BigInteger) -> Unit) {
            for ((state, count) in byState) {
                action(state, count)
            }
        }

        fun release() {
            byState.values.forEach { count -> byteBudget.release(bytesOf(count)) }
        }
    }

    private companion object {
        /** Counts stop here. The numbers would get too large to be of use, and too costly. */
        val TOO_MANY: BigInteger = BigInteger.TWO.pow(4_096)

        /** An entry of the map, and a number without its digits. */
        const val BYTES_PER_COUNT: Long = 64L

        /** Digits that take about as long to add and to multiply as one step elsewhere. */
        const val BITS_PER_STEP: Int = 512

        fun bytesOf(count: BigInteger): Long = BYTES_PER_COUNT + count.bitLength() / Byte.SIZE_BITS
    }
}
