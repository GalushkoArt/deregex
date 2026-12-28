package art.galushko.deregex.internal.collections

import art.galushko.deregex.internal.limits.ByteBudget

/**
 * Directed graph that grows by one node or edge at a time. Both are numbered in the order in which they are added.
 *
 * The edges that leave a node form a linked list. [latest] holds the edge of each node that was added last, and
 * [previous] leads from each edge to the one before it. All arrays are charged to the byte budget.
 */
internal class LinkedEdges(byteBudget: ByteBudget) {
    private val latest = IntBuffer(byteBudget)
    private val previous = IntBuffer(byteBudget)
    private val targets = IntBuffer(byteBudget)

    val nodeCount: Int
        get() = latest.size

    val edgeCount: Int
        get() = targets.size

    fun addNode(): Int {
        latest.add(NONE)
        return nodeCount - 1
    }

    fun addEdge(from: Int, to: Int): Int {
        targets.add(to)
        previous.add(latest.getAt(from))
        latest.setAt(from, edgeCount - 1)
        return edgeCount - 1
    }

    fun targetOf(edge: Int): Int = targets.getAt(edge)

    /** Runs [action] for every edge that leaves [node], the latest first. */
    inline fun forEachEdge(node: Int, action: (Int) -> Unit) {
        var edge = latest.getAt(node)
        while (edge != NONE) {
            action(edge)
            edge = previous.getAt(edge)
        }
    }

    fun release() {
        latest.release()
        previous.release()
        targets.release()
    }

    companion object {
        const val NONE: Int = -1
    }
}
