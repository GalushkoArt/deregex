package art.galushko.deregex.internal.automaton

import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.collections.IntBuffer
import art.galushko.deregex.internal.collections.IntPair
import art.galushko.deregex.internal.collections.IntSetTable
import art.galushko.deregex.internal.limits.WorkBudget

/**
 * Makes automata deterministic by the subset construction. A state of the result stands for the set of all states that
 * the original automaton can be in after the same input. There is no state for the empty set, so an input that leads
 * nowhere has no edge.
 */
internal object SubsetDeterminizer {
    /**
     * Like [determinize], but returns `null` if a limit is exceeded, or if the result has more states than
     * [ReachableLengths.of] can handle for [maxOutputLength]. It leaves enough of the work budget to go on without it.
     */
    fun determinizeOrNull(ctx: CompileContext, automaton: Automaton, maxOutputLength: Int): Automaton? {
        val limits = ctx.limits
        val maxStates =
            minOf(limits.maxDfaStates, ReachableLengths.maxStates(maxOutputLength, limits.maxReachabilityBytes))
        val workBudget = ctx.workBudget.limitedTo(limits.determinizationWorkSteps, limits.reservedWorkSteps)
        return try {
            determinize(ctx, automaton, maxStates, workBudget)
        } catch (expectedLimit: RegexLimitExceededException) {
            null
        }
    }

    /** Returns [automaton] itself if it is deterministic already. */
    fun determinize(
        ctx: CompileContext,
        automaton: Automaton,
        maxStates: Int = ctx.limits.maxDfaStates,
        workBudget: WorkBudget = ctx.workBudget,
    ): Automaton {
        if (automaton.isDeterministic()) {
            ctx.checkLimit("states", automaton.numStates.toLong(), maxStates.toLong())
            ctx.checkLimit("dfaTransitions", automaton.edgeCount.toLong(), ctx.limits.maxDfaTransitions)
            return automaton
        }
        return ctx.automatonBudget.scoped {
            ctx.automatonBudget.reserve(automaton.outgoingBytes())
            SubsetSearch(ctx, automaton, maxStates, workBudget).run()
        }
    }

    /** Breadth-first search over the subsets, whose ids are the states of the result. The caller releases the bytes. */
    private class SubsetSearch(
        private val ctx: CompileContext,
        private val automaton: Automaton,
        private val maxStates: Int,
        private val workBudget: WorkBudget,
    ) {
        private val byteBudget = ctx.automatonBudget
        private val subsets = IntSetTable(byteBudget)
        private val candidate = IntBuffer(byteBudget)
        private val offsets = IntBuffer(byteBudget)
        private val minterms = IntBuffer(byteBudget)
        private val targets = IntBuffer(byteBudget)

        /** The edges that leave the current subset, each as an [IntPair] of its minterm and its target. */
        private var edges = LongArray(0)

        fun run(): Automaton {
            automaton.initialStates.forEach(candidate::add)
            candidateId()
            var next = 0
            while (next < subsets.size) {
                workBudget.charge(1L)
                offsets.add(targets.size)
                addEdges(next++)
            }
            offsets.add(targets.size)
            return Automaton(
                initialStates = intArrayOf(0),
                accepting = acceptingSubsets(),
                outOffsets = offsets.detach(),
                outMinterms = minterms.detach(),
                outTargets = targets.detach(),
            )
        }

        /** For each minterm, the targets of all edges with this minterm are the next subset. */
        private fun addEdges(subset: Int) {
            val edgeCount = collectEdges(subset)
            var edge = 0
            while (edge < edgeCount) {
                val minterm = IntPair(edges[edge]).first
                candidate.clear()
                while (edge < edgeCount && IntPair(edges[edge]).first == minterm) {
                    candidate.add(IntPair(edges[edge++]).second)
                }
                candidate.sortDistinct()
                val target = candidateId()
                ctx.checkLimit("dfaTransitions", targets.size + 1L, ctx.limits.maxDfaTransitions)
                minterms.add(minterm)
                targets.add(target)
            }
        }

        /** Puts the edges that leave the members of [subset] into [edges], sorted, and returns their number. */
        private fun collectEdges(subset: Int): Int {
            var count = 0
            forEachMember(subset) { state -> count += automaton.outOffsets[state + 1] - automaton.outOffsets[state] }
            workBudget.charge(count.toLong())
            if (count > edges.size) {
                byteBudget.release(edges.size * LONG_BYTES)
                edges = LongArray(0)
                byteBudget.reserve(count * LONG_BYTES)
                edges = LongArray(count)
            }
            var size = 0
            forEachMember(subset) { state ->
                for (edge in automaton.outOffsets[state] until automaton.outOffsets[state + 1]) {
                    edges[size++] = IntPair(automaton.outMinterms[edge], automaton.outTargets[edge]).packed
                }
            }
            edges.sort(0, count)
            return count
        }

        /** Id of the subset in [candidate], which is a new state if it was not seen before. */
        private fun candidateId(): Int {
            val known = subsets.idOf(candidate)
            if (known != IntSetTable.NONE) {
                return known
            }
            val storedBytes = (subsets.memberCount.toLong() + candidate.size) * INT_BYTES
            ctx.checkLimit("subsetStorage", storedBytes, ctx.limits.maxSubsetStorageBytes)
            ctx.checkLimit("states", subsets.size + 1L, maxStates.toLong())
            subsets.add(candidate)
            return subsets.size - 1
        }

        /** A subset accepts if one of its members does. The subsets are not needed afterwards. */
        private fun acceptingSubsets(): BooleanArray {
            byteBudget.reserve(subsets.size.toLong())
            val accepting = BooleanArray(subsets.size)
            for (subset in accepting.indices) {
                forEachMember(subset) { state -> accepting[subset] = accepting[subset] || automaton.accepting[state] }
            }
            subsets.release()
            return accepting
        }

        private inline fun forEachMember(subset: Int, action: (Int) -> Unit) {
            for (i in subsets.startOf(subset) until subsets.startOf(subset + 1)) {
                action(subsets.memberAt(i))
            }
        }
    }

    private const val INT_BYTES: Long = 4L
    private const val LONG_BYTES: Long = 8L
}
