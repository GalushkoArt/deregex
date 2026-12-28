package art.galushko.deregex.internal.collections

import art.galushko.deregex.internal.limits.ByteBudget
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class LinkedEdgesTest {
    private val byteBudget = ByteBudget("", "memory", limitBytes = 100_000L)
    private val edges = LinkedEdges(byteBudget)

    @Test
    fun nodesAndEdgesAreNumberedInTheOrderInWhichTheyAreAdded() {
        assertThat(List(3) { edges.addNode() }).containsExactly(0, 1, 2)
        assertThat(listOf(edges.addEdge(0, 1), edges.addEdge(2, 0), edges.addEdge(0, 2))).containsExactly(0, 1, 2)
        assertThat(edges.nodeCount).isEqualTo(3)
        assertThat(edges.edgeCount).isEqualTo(3)
    }

    @Test
    fun theEdgesOfANodeAreVisitedFromTheLatestToTheFirst() {
        repeat(3) { edges.addNode() }
        edges.addEdge(0, 1)
        edges.addEdge(2, 0)
        edges.addEdge(0, 2)
        edges.addEdge(0, 0)

        assertThat(targetsFrom(0)).containsExactly(0, 2, 1)
        assertThat(targetsFrom(1)).isEmpty()
        assertThat(targetsFrom(2)).containsExactly(0)
    }

    @Test
    fun allMemoryIsReturned() {
        repeat(100) { edges.addNode() }
        repeat(100) { node -> edges.addEdge(node, node) }

        edges.release()

        assertThat(byteBudget.usedBytes).isZero()
    }

    private fun targetsFrom(node: Int): List<Int> {
        val targets = ArrayList<Int>()
        edges.forEachEdge(node) { edge -> targets.add(edges.targetOf(edge)) }
        return targets
    }
}
