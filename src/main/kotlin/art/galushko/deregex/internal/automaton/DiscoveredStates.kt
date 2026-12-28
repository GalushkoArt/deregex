package art.galushko.deregex.internal.automaton

import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.collections.IntPair
import art.galushko.deregex.internal.collections.LongIdMap
import art.galushko.deregex.internal.limits.ByteBudget

/**
 * Numbers the states that a search discovers, each of them a pair of numbers. The ids are given out in the order of
 * discovery, so a breadth-first search visits the states by counting up to [size], which grows in the meantime.
 */
internal class DiscoveredStates(
    private val ctx: CompileContext,
    private val limitName: String,
    private val maxStates: Int,
    byteBudget: ByteBudget = ctx.automatonBudget,
) {
    private val ids = LongIdMap(byteBudget)

    val size: Int
        get() = ids.size

    operator fun get(id: Int): IntPair = IntPair(ids.keyAt(id))

    /** Id of [state], which is new if it was not seen before. */
    fun idOf(state: IntPair): Int {
        val known = ids.idOf(state.packed)
        if (known != LongIdMap.NONE) {
            return known
        }
        ctx.checkLimit(limitName, size + 1L, maxStates.toLong())
        ids.add(state.packed)
        return size - 1
    }

    fun release() {
        ids.release()
    }
}
