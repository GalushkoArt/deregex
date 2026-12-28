package art.galushko.deregex.internal.automaton

import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.collections.IntBuffer
import art.galushko.deregex.internal.collections.IntPair
import art.galushko.deregex.internal.collections.LinkedEdges

/**
 * The positions of a pattern, which are the places where it reads a character, and which of them can follow each other.
 * They become the states of an automaton that is in a state after it has read the character of that position.
 *
 * Position 0 stands for the start of the pattern and reads nothing.
 */
internal class PositionGraph(private val ctx: CompileContext) {
    private val byteBudget = ctx.automatonBudget
    private val followers = LinkedEdges(byteBudget)

    /** The minterms that each position reads. */
    private val minterms = ArrayList<IntArray>()
    private var mintermCount: Long = 0L

    init {
        addNode(readMinterms = IntArray(0))
    }

    /** Adds a position that reads one of [readMinterms], of which there is at least one. */
    fun addPosition(readMinterms: IntArray): Int {
        ctx.checkLimit("nfaStates", minterms.size + 1L, ctx.limits.maxNfaStates.toLong())
        // Something leads to every position, so the automaton gets at least this many edges.
        mintermCount += readMinterms.size
        ctx.checkLimit("nfaTransitions", mintermCount, ctx.limits.maxNfaTransitions)
        return addNode(readMinterms)
    }

    /** Lets each position in [next] follow each position in [positions]. */
    fun connect(positions: IntArray, next: IntArray) {
        for (position in positions) {
            for (follower in next) {
                ctx.workBudget.charge(1L)
                ctx.checkLimit("nfaTransitions", followers.edgeCount + 1L, ctx.limits.maxNfaTransitions)
                followers.addEdge(position, follower)
            }
        }
    }

    /**
     * Automaton for a pattern that starts with one of the positions in [first] and ends with one of those in [last], or
     * matches the empty string if it is [nullable]. The graph must not be used afterwards.
     */
    fun toAutomaton(first: IntArray, last: IntArray, nullable: Boolean): Automaton {
        first.forEach { position -> followers.addEdge(START, position) }
        val accepting = BooleanArray(minterms.size)
        last.forEach { position -> accepting[position] = true }
        accepting[START] = nullable

        val builder = AutomatonBuilder(ctx, stateCapacity = minterms.size, edgeCapacity = countEdgesAtMost())
        val next = IntBuffer(byteBudget)
        for (position in minterms.indices) {
            builder.startState(accepting[position])
            next.clear()
            followers.forEachEdge(position) { edge -> next.add(followers.targetOf(edge)) }
            // Nested repeats can add a follower twice.
            next.sortDistinct()
            addEdges(builder, next)
        }
        next.release()
        release()
        return builder.build(initialStates = intArrayOf(START))
    }

    private fun addNode(readMinterms: IntArray): Int {
        byteBudget.reserve(POSITION_BYTES)
        minterms.add(readMinterms)
        return followers.addNode()
    }

    private fun countEdgesAtMost(): Int {
        var count = 0L
        for (edge in 0 until followers.edgeCount) {
            count += minterms[followers.targetOf(edge)].size
        }
        return minOf(count, ctx.limits.maxNfaTransitions).toInt()
    }

    /** Adds the edges from the open state of [builder] to the positions in [next], in the order that it asks for. */
    private fun addEdges(builder: AutomatonBuilder, next: IntBuffer) {
        var count = 0
        for (i in 0 until next.size) {
            count += minterms[next.getAt(i)].size
        }
        ctx.checkLimit("nfaTransitions", builder.edgeCount.toLong() + count, ctx.limits.maxNfaTransitions)
        byteBudget.reserve(count * LONG_BYTES)
        val edges = LongArray(count)
        var size = 0
        for (i in 0 until next.size) {
            for (minterm in minterms[next.getAt(i)]) {
                edges[size++] = IntPair(minterm, next.getAt(i)).packed
            }
        }
        edges.sort()
        for (edge in edges) {
            builder.addEdge(minterm = IntPair(edge).first, target = IntPair(edge).second)
        }
        byteBudget.release(count * LONG_BYTES)
    }

    private fun release() {
        byteBudget.release(minterms.size * POSITION_BYTES)
        minterms.clear()
        minterms.trimToSize()
        followers.release()
    }

    private companion object {
        const val START: Int = 0
        const val LONG_BYTES: Long = 8L

        /** One reference, twice because the old array of the list is alive while the list grows. */
        const val POSITION_BYTES: Long = 8L
    }
}
