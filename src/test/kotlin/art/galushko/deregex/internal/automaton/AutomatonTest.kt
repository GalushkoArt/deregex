package art.galushko.deregex.internal.automaton

import art.galushko.deregex.testsupport.TestThreads
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class AutomatonTest {
    @Test
    fun anAutomatonIsDeterministicIfNoStateHasTwoEdgesForAMinterm() {
        assertThat(automatonOf(2, initial = listOf(0), accepting = setOf(1), Edge(0, 0, 1), Edge(0, 1, 1)).isDeterministic()).isTrue()
        assertThat(automatonOf(2, initial = listOf(0), accepting = setOf(1), Edge(0, 0, 0), Edge(0, 0, 1)).isDeterministic()).isFalse()
    }

    @Test
    fun anAutomatonWithTwoInitialStatesIsNotDeterministic() {
        assertThat(automatonOf(2, initial = listOf(0, 1), accepting = setOf(1), Edge(0, 0, 1)).isDeterministic()).isFalse()
    }

    @Test
    fun theTargetOfAnEdgeIsFoundByItsMinterm() {
        val automaton = automatonOf(
            3, initial = listOf(0), accepting = setOf(2),
            Edge(0, 1, 1), Edge(0, 4, 2), Edge(1, 4, 2),
        )

        assertThat(automaton.targetOf(0, minterm = 1)).isEqualTo(1)
        assertThat(automaton.targetOf(0, minterm = 4)).isEqualTo(2)
        assertThat(automaton.targetOf(0, minterm = 2)).isEqualTo(Automaton.NO_STATE)
        assertThat(automaton.targetOf(1, minterm = 1)).isEqualTo(Automaton.NO_STATE)
        assertThat(automaton.targetOf(2, minterm = 1)).isEqualTo(Automaton.NO_STATE)
    }

    @Test
    fun inTopologicalOrderEveryEdgeLeadsForward() {
        val automaton = automatonOf(
            4, initial = listOf(2), accepting = setOf(1),
            Edge(0, 0, 1), Edge(2, 0, 0), Edge(2, 1, 3), Edge(3, 0, 0),
        )

        assertThat(automaton.topologicalOrder()).containsExactly(2, 3, 0, 1)
    }

    @Test
    fun thereIsNoTopologicalOrderIfThereIsACycle() {
        val automaton = automatonOf(
            2, initial = listOf(0), accepting = setOf(1),
            Edge(0, 0, 1), Edge(1, 0, 0),
        )

        assertThat(automaton.topologicalOrder()).isNull()
    }

    @Test
    fun incomingEdgesAreGroupedByTargetAndSortedBySource() {
        val automaton = automatonOf(
            3, initial = listOf(0), accepting = setOf(1),
            Edge(0, 0, 1), Edge(0, 1, 2), Edge(1, 1, 1), Edge(2, 0, 1),
        )

        val incoming = automaton.incomingEdges()

        assertThat(incoming.offsets).containsExactly(0, 0, 3, 4)
        assertThat(incoming.sources).containsExactly(0, 1, 2, 0)
        assertThat(incoming.minterms).containsExactly(0, 1, 0, 1)
    }

    @Test
    fun incomingEdgesAreKeptUntilTheyAreDropped() {
        val automaton = automatonOf(
            2, initial = listOf(0), accepting = setOf(1),
            Edge(0, 0, 1),
        )

        val first = automaton.incomingEdges()

        assertThat(automaton.incomingEdges()).isSameAs(first)
        automaton.dropIncomingEdges()
        assertThat(automaton.incomingEdges()).isNotSameAs(first)
    }

    @Test
    fun threadsShareTheIncomingEdges() {
        val automaton = automatonOf(
            2, initial = listOf(0), accepting = setOf(1),
            Edge(0, 0, 1),
        )

        val seen = TestThreads.race(threads = 8) { automaton.incomingEdges() }

        assertThat(seen).allSatisfy { edges -> assertThat(edges).isSameAs(seen.first()) }
    }
}
