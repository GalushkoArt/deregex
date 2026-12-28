package art.galushko.deregex.internal.automaton

import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.collections.IntBuffer
import art.galushko.deregex.internal.collections.StateSet

/**
 * Collects the states and edges of an [Automaton]. The states are added in the order of their ids. Each is opened with
 * [startState] and then gets its edges with [addEdge], sorted by minterm and target.
 *
 * All arrays are charged to [CompileContext.automatonBudget]. States that are of no use are removed in place, so the
 * automaton never takes memory twice. Whoever finds the states pays for that work.
 */
internal class AutomatonBuilder(
    private val ctx: CompileContext,
    stateCapacity: Int = DEFAULT_CAPACITY,
    edgeCapacity: Int = DEFAULT_CAPACITY,
) {
    private val byteBudget = ctx.automatonBudget
    private val acceptingStates = IntBuffer(byteBudget)
    private val offsets = IntBuffer(byteBudget, stateCapacity + 1)
    private val minterms = IntBuffer(byteBudget, edgeCapacity)
    private val targets = IntBuffer(byteBudget, edgeCapacity)

    val edgeCount: Int
        get() = targets.size

    fun startState(accepts: Boolean) {
        if (accepts) {
            acceptingStates.add(offsets.size)
        }
        offsets.add(edgeCount)
    }

    fun addEdge(minterm: Int, target: Int) {
        ctx.checkLimit("nfaTransitions", edgeCount + 1L, ctx.limits.maxNfaTransitions)
        minterms.add(minterm)
        targets.add(target)
    }

    /**
     * Automaton of the states that lie on a path from one of the [initialStates], which are ascending, to an accepting
     * state. They keep their order but get new ids. The builder must not be used afterwards.
     */
    fun build(initialStates: IntArray): Automaton {
        val numStates = offsets.size
        offsets.add(edgeCount)
        val useful = usefulStates(initialStates, numStates)
        val kept = useful.size
        var nextId = 0
        val newIds = IntArray(numStates) { state -> if (state in useful) nextId++ else DROPPED }
        useful.release()
        if (kept < numStates) {
            ctx.workBudget.charge(kept.toLong())
            dropStates(newIds, kept)
        }
        val accepting = BooleanArray(kept)
        for (i in 0 until acceptingStates.size) {
            val id = newIds[acceptingStates.getAt(i)]
            if (id != DROPPED) {
                accepting[id] = true
            }
        }
        acceptingStates.release()
        return assemble(initialStates.map(newIds::get).filter { id -> id != DROPPED }.toIntArray(), accepting)
    }

    private fun usefulStates(initialStates: IntArray, numStates: Int): StateSet {
        val reached = statesReachedFrom(initialStates, numStates)
        val useful = statesLeadingToAcceptance(among = reached, numStates)
        reached.release()
        return useful
    }

    private fun statesReachedFrom(initialStates: IntArray, numStates: Int): StateSet {
        val reached = StateSet(numStates, byteBudget)
        initialStates.forEach(reached::add)
        var next = 0
        while (next < reached.size) {
            ctx.workBudget.charge(1L)
            val state = reached.getAt(next++)
            for (edge in offsets.getAt(state) until offsets.getAt(state + 1)) {
                reached.add(targets.getAt(edge))
            }
        }
        return reached
    }

    /** Follows the edges backwards from the accepting states. */
    private fun statesLeadingToAcceptance(among: StateSet, numStates: Int): StateSet {
        val leading = StateSet(numStates, byteBudget)
        for (i in 0 until acceptingStates.size) {
            if (acceptingStates.getAt(i) in among) {
                leading.add(acceptingStates.getAt(i))
            }
        }
        val sourceBytes = (numStates + 1L + edgeCount) * INT_BYTES
        byteBudget.reserve(sourceBytes)
        val sources = SourcesByTarget(numStates)
        var next = 0
        while (next < leading.size) {
            ctx.workBudget.charge(1L)
            val state = leading.getAt(next++)
            for (i in sources.starts[state] until sources.starts[state + 1]) {
                if (sources.states[i] in among) {
                    leading.add(sources.states[i])
                }
            }
        }
        byteBudget.release(sourceBytes)
        return leading
    }

    /** The states that the edges come from, grouped by the states that they lead to with a counting sort. */
    private inner class SourcesByTarget(numStates: Int) {
        /** Index of the first source of each target in [states]. */
        val starts = IntArray(numStates + 1)
        val states = IntArray(edgeCount)

        init {
            for (edge in 0 until edgeCount) {
                starts[targets.getAt(edge)]++
            }
            for (state in 1..numStates) {
                starts[state] += starts[state - 1]
            }
            // The starts are still the ends of the groups here. Filling the groups backwards moves them to the front.
            for (state in 0 until numStates) {
                for (edge in offsets.getAt(state) until offsets.getAt(state + 1)) {
                    states[--starts[targets.getAt(edge)]] = state
                }
            }
        }
    }

    /** Moves the states that are kept, and the edges between them, to the front of the arrays. */
    private fun dropStates(newIds: IntArray, kept: Int) {
        var keptEdges = 0
        for (state in newIds.indices) {
            if (newIds[state] == DROPPED) {
                continue
            }
            val edges = offsets.getAt(state) until offsets.getAt(state + 1)
            offsets.setAt(newIds[state], keptEdges)
            for (edge in edges) {
                val target = newIds[targets.getAt(edge)]
                if (target != DROPPED) {
                    minterms.setAt(keptEdges, minterms.getAt(edge))
                    targets.setAt(keptEdges++, target)
                }
            }
        }
        offsets.setAt(kept, keptEdges)
        offsets.truncate(kept + 1)
        minterms.truncate(keptEdges)
        targets.truncate(keptEdges)
    }

    /** The caller has to charge the automaton where it keeps it, because this budget gets back all bytes. */
    private fun assemble(initialStates: IntArray, accepting: BooleanArray): Automaton {
        val outOffsets = offsets.detach()
        val outMinterms = minterms.detach()
        val outTargets = targets.detach()
        byteBudget.release((outOffsets.size.toLong() + outMinterms.size + outTargets.size) * INT_BYTES)
        return if (accepting.isEmpty()) Automaton.EMPTY else Automaton(initialStates, accepting, outOffsets, outMinterms, outTargets)
    }

    private companion object {
        const val DEFAULT_CAPACITY: Int = 16
        const val INT_BYTES: Long = 4L
        const val DROPPED: Int = -1
    }
}
