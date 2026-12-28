package art.galushko.deregex.internal.generation

import art.galushko.deregex.internal.collections.IntBuffer
import art.galushko.deregex.internal.limits.ByteBudget
import art.galushko.deregex.internal.limits.saturatingPlus

/**
 * States in ascending order, each with a number of strings that is larger than 0. The numbers saturate at
 * [ULong.MAX_VALUE]. Without [counts] every listed state counts 1.
 */
internal class StateCounts(val states: IntArray, private val counts: LongArray?) {
    val size: Int
        get() = states.size

    val estimatedBytes: Long
        get() = BASE_BYTES + size * (if (counts == null) STATE_BYTES else STATE_BYTES + COUNT_BYTES)

    fun countAt(index: Int): ULong = if (counts == null) 1UL else counts[index].toULong()

    /** Number of strings of [state], which is 0 for a state that is not listed. */
    fun countOf(state: Int): ULong {
        val index = states.binarySearch(state)
        return if (index >= 0) countAt(index) else 0UL
    }

    /** Collects counts in any order. One instance serves many steps of a computation. */
    class Accumulator(numStates: Int, private val keepsCounts: Boolean, byteBudget: ByteBudget) {
        private val sums: LongArray
        private val states: IntBuffer

        init {
            byteBudget.reserve(numStates * COUNT_BYTES)
            sums = LongArray(numStates)
            states = IntBuffer(byteBudget)
        }

        val size: Int
            get() = states.size

        fun add(state: Int, count: ULong) {
            if (sums[state] == 0L) {
                states.add(state)
            }
            sums[state] = (sums[state].toULong() saturatingPlus count).toLong()
        }

        /** Returns what was added since the last call. The caller has to charge the result to a budget. */
        fun take(): StateCounts {
            val sorted = states.toArray().apply { sort() }
            states.clear()
            val counts = if (keepsCounts) LongArray(sorted.size) { i -> sums[sorted[i]] } else null
            sorted.forEach { state -> sums[state] = 0L }
            return StateCounts(sorted, counts)
        }
    }

    companion object {
        private const val STATE_BYTES: Long = 4L
        private const val COUNT_BYTES: Long = 8L

        /** Headers of the object and its two arrays, and the reference to it. */
        private const val BASE_BYTES: Long = 64L

        val EMPTY: StateCounts = StateCounts(IntArray(0), counts = null)
    }
}
