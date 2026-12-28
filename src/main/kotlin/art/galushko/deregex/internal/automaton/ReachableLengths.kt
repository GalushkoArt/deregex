package art.galushko.deregex.internal.automaton

import art.galushko.deregex.internal.collections.StateSet
import art.galushko.deregex.internal.limits.ByteBudget
import art.galushko.deregex.internal.limits.WorkBudget
import java.util.BitSet

/**
 * The lengths of the strings that an automaton accepts, up to a maximum, and for each state the shortest and the
 * longest prefix that leads to it. All lengths count UTF-16 code units.
 */
internal class ReachableLengths private constructor(
    private val accepted: BitSet,
    private val shortestPrefix: IntArray,
    private val longestPrefix: IntArray,
) {
    operator fun contains(length: Int): Boolean = accepted.get(length)

    fun firstIn(range: IntRange): Int? =
        if (range.isEmpty()) null else accepted.nextSetBit(range.first).takeIf { length -> length in range }

    fun lastIn(range: IntRange): Int? =
        if (range.isEmpty()) null else accepted.previousSetBit(range.last).takeIf { length -> length in range }

    /** `false` if no string of [length] leads to [state]. The answer can be `true` for a length in a gap. */
    fun mayReach(state: Int, length: Int): Boolean = length >= shortestPrefix[state] && length <= longestPrefix[state]

    fun estimatedBytes(): Long = BASE_BYTES + accepted.size() / BITS_PER_BYTE + shortestPrefix.size * RETAINED_BYTES_PER_STATE

    /** Follows all strings at once: step `n` holds the states that some string of length `n` leads to. */
    private class Search(
        private val automaton: Automaton,
        private val alphabet: MintermAlphabet,
        private val maxLength: Int,
        private val byteBudget: ByteBudget,
        private val workBudget: WorkBudget,
    ) {
        private val accepted: BitSet
        private val shortestPrefix: IntArray
        private val longestPrefix: IntArray

        /** States one and two units ahead. A character of two units leads to the second. */
        private var next: StateSet
        private var afterNext: StateSet

        init {
            byteBudget.reserve(maxLength / BITS_PER_BYTE + 1L + automaton.numStates * RETAINED_BYTES_PER_STATE)
            accepted = BitSet(maxLength + 1)
            shortestPrefix = IntArray(automaton.numStates) { Int.MAX_VALUE }
            longestPrefix = IntArray(automaton.numStates) { -1 }
            next = StateSet(automaton.numStates, byteBudget)
            afterNext = StateSet(automaton.numStates, byteBudget)
        }

        fun run(): ReachableLengths {
            automaton.initialStates.forEach(next::add)
            var length = 0
            var states = takeNext()
            // The states of the last lengths, the latest first.
            val earlier = ArrayDeque<IntArray>()
            while (length <= maxLength && (states.isNotEmpty() || next.size > 0)) {
                record(states, length, period = 0)
                val period = periodOf(states, earlier)
                if (period > 0) {
                    record(states, length, period)
                    if (period == 2) {
                        record(earlier.first(), length + 1, period)
                    }
                    break
                }
                expand(states)
                earlier.addFirst(states)
                if (earlier.size > LONGEST_CYCLE + 1) {
                    byteBudget.release(bytesOf(earlier.removeLast()))
                }
                states = takeNext()
                length++
            }
            return ReachableLengths(accepted, shortestPrefix, longestPrefix)
        }

        private fun expand(states: IntArray) {
            for (state in states) {
                workBudget.charge(1L)
                for (edge in automaton.outOffsets[state] until automaton.outOffsets[state + 1]) {
                    workBudget.charge(1L)
                    val reached = if (alphabet.widths[automaton.outMinterms[edge]] == 1) next else afterNext
                    reached.add(automaton.outTargets[edge])
                }
            }
        }

        private fun takeNext(): IntArray {
            byteBudget.reserve(next.size * INT_BYTES)
            val states = next.toSortedArray()
            next.clear()
            next = afterNext.also { afterNext = next }
            return states
        }

        /**
         * Number of steps after which the search repeats itself, or 0 if that is not known. Patterns such as
         * `[a-z]+` and `(?:ab)+` get there soon, and then all longer lengths are known without a search.
         */
        private fun periodOf(states: IntArray, earlier: List<IntArray>): Int = when {
            earlier.size > 1 && states.contentEquals(earlier[0]) && states.contentEquals(earlier[1]) -> 1
            earlier.size > 2 && states.contentEquals(earlier[1]) && earlier[0].contentEquals(earlier[2]) -> 2
            else -> 0
        }

        /** Notes that [states] are reached after [length], and with a [period] also after every so many units more. */
        private fun record(states: IntArray, length: Int, period: Int) {
            if (length > maxLength) {
                return
            }
            val last = if (period == 0) length else maxLength - (maxLength - length) % period
            for (state in states) {
                shortestPrefix[state] = minOf(shortestPrefix[state], length)
                longestPrefix[state] = maxOf(longestPrefix[state], last)
            }
            if (states.any { state -> automaton.accepting[state] }) {
                for (accepting in length..last step maxOf(1, period)) {
                    accepted.set(accepting)
                }
            }
        }
    }

    companion object {
        private const val LONGEST_CYCLE: Int = 2
        private const val BITS_PER_BYTE: Int = 8
        private const val INT_BYTES: Long = 4L
        private const val BASE_BYTES: Long = 96L
        private const val RETAINED_BYTES_PER_STATE: Long = 2 * INT_BYTES

        val EMPTY: ReachableLengths = ReachableLengths(BitSet(0), IntArray(0), IntArray(0))

        fun of(
            automaton: Automaton,
            alphabet: MintermAlphabet,
            maxLength: Int,
            byteBudget: ByteBudget,
            workBudget: WorkBudget,
        ): ReachableLengths =
            if (automaton.isEmpty || maxLength < 0) EMPTY else Search(automaton, alphabet, maxLength, byteBudget, workBudget).run()

        /** Number of states beyond which [of] always runs out of [maxBytes]. */
        fun maxStates(maxLength: Int, maxBytes: Long): Int =
            ((maxBytes - maxLength / BITS_PER_BYTE) / RETAINED_BYTES_PER_STATE).toInt()

        private fun bytesOf(states: IntArray): Long = states.size * INT_BYTES
    }
}
