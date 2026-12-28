package art.galushko.deregex.internal.automaton

import art.galushko.deregex.internal.limits.WorkBudget

/**
 * Finite automaton whose edges read one minterm each. Every state lies on a path from an initial to an accepting
 * state. The automaton is deterministic or not, depending on the stage that built it.
 *
 * The edges are held in arrays. Those that leave state `q` have the indexes `outOffsets[q] until outOffsets[q + 1]`.
 * They are distinct and sorted by minterm, then by target.
 */
internal class Automaton(
    val initialStates: IntArray,
    val accepting: BooleanArray,
    val outOffsets: IntArray,
    val outMinterms: IntArray,
    val outTargets: IntArray,
) {
    private val incomingLock = Any()

    @Volatile
    private var incoming: IncomingEdges? = null

    val numStates: Int
        get() = accepting.size

    val edgeCount: Int
        get() = outTargets.size

    val isEmpty: Boolean
        get() = numStates == 0

    fun isDeterministic(): Boolean =
        initialStates.size <= 1 && (0 until numStates).all { state ->
            (outOffsets[state] + 1 until outOffsets[state + 1]).none { edge -> outMinterms[edge] == outMinterms[edge - 1] }
        }

    /** First edge of [state] with a minterm not below [minterm]. */
    fun lowerBoundEdge(state: Int, minterm: Int): Int {
        var from = outOffsets[state]
        var until = outOffsets[state + 1]
        while (from < until) {
            val middle = (from + until) ushr 1
            if (outMinterms[middle] < minterm) from = middle + 1 else until = middle
        }
        return from
    }

    /** Runs [action] for the target of every edge that leaves [state] with [minterm]. */
    inline fun forEachTarget(state: Int, minterm: Int, workBudget: WorkBudget, action: (Int) -> Unit) {
        var edge = lowerBoundEdge(state, minterm)
        val end = outOffsets[state + 1]
        workBudget.charge(1L)
        while (edge < end && outMinterms[edge] == minterm) {
            workBudget.charge(1L)
            action(outTargets[edge++])
        }
    }

    /** Target of the edge that leaves [state] with [minterm] in a deterministic automaton, or [NO_STATE]. */
    fun targetOf(state: Int, minterm: Int): Int {
        val edge = lowerBoundEdge(state, minterm)
        return if (edge < outOffsets[state + 1] && outMinterms[edge] == minterm) outTargets[edge] else NO_STATE
    }

    /** All states in an order in which every edge leads forward, or `null` if there is a cycle. */
    fun topologicalOrder(): IntArray? {
        val openEdges = IntArray(numStates)
        outTargets.forEach { target -> openEdges[target]++ }
        val order = IntArray(numStates)
        var size = 0
        for (state in 0 until numStates) {
            if (openEdges[state] == 0) {
                order[size++] = state
            }
        }
        var next = 0
        while (next < size) {
            val state = order[next++]
            for (edge in outOffsets[state] until outOffsets[state + 1]) {
                if (--openEdges[outTargets[edge]] == 0) {
                    order[size++] = outTargets[edge]
                }
            }
        }
        return order.takeIf { size == numStates }
    }

    /**
     * The incoming edges, built on first use by one thread while the others wait, because they are half of the
     * automaton. Callers keep the result in a local variable for one pass over the edges and in no field, or
     * [dropIncomingEdges] could not free it.
     */
    fun incomingEdges(): IncomingEdges =
        incoming ?: synchronized(incomingLock) {
            incoming ?: IncomingEdges.of(this).also { built -> incoming = built }
        }

    /** Frees the incoming edges until they are needed again. It takes no lock, so it can run under any other. */
    fun dropIncomingEdges() {
        incoming = null
    }

    /** Bytes of the automaton with its incoming edges. */
    fun estimatedBytes(): Long = outgoingBytes() + numStates * INCOMING_BYTES_PER_STATE + edgeCount * BYTES_PER_EDGE

    fun outgoingBytes(): Long = BASE_BYTES + numStates * OUTGOING_BYTES_PER_STATE + edgeCount * BYTES_PER_EDGE

    /** Edges grouped by target state, and by ascending source within a target. */
    class IncomingEdges private constructor(
        val offsets: IntArray,
        val minterms: IntArray,
        val sources: IntArray,
    ) {
        companion object {
            fun of(automaton: Automaton): IncomingEdges {
                val offsets = IntArray(automaton.numStates + 1)
                automaton.outTargets.forEach { target -> offsets[target + 1]++ }
                for (state in 0 until automaton.numStates) {
                    offsets[state + 1] += offsets[state]
                }
                val minterms = IntArray(automaton.edgeCount)
                val sources = IntArray(automaton.edgeCount)
                val nextSlots = offsets.copyOf(automaton.numStates)
                for (source in 0 until automaton.numStates) {
                    for (edge in automaton.outOffsets[source] until automaton.outOffsets[source + 1]) {
                        val slot = nextSlots[automaton.outTargets[edge]]++
                        minterms[slot] = automaton.outMinterms[edge]
                        sources[slot] = source
                    }
                }
                return IncomingEdges(offsets, minterms, sources)
            }
        }
    }

    companion object {
        const val NO_STATE: Int = -1

        private const val BASE_BYTES: Long = 160L

        /** Offset and accepting flag. */
        private const val OUTGOING_BYTES_PER_STATE: Long = 5L

        /** Offset, and the slot counter that is needed to build the edges. */
        private const val INCOMING_BYTES_PER_STATE: Long = 8L

        /** Minterm and the state at the other end. */
        private const val BYTES_PER_EDGE: Long = 8L

        /** Accepts nothing. */
        val EMPTY: Automaton = Automaton(IntArray(0), BooleanArray(0), IntArray(1), IntArray(0), IntArray(0))
    }
}
