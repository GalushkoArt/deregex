package art.galushko.deregex.internal.automaton

import art.galushko.deregex.RegexLimitExceededException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class AutomatonBuilderTest {
    private val ctx = contextOf()

    @Test
    fun anAutomatonWithoutUselessStatesIsBuiltAsItWasDescribed() {
        val edges = arrayOf(Edge(0, 0, 1), Edge(0, 1, 0), Edge(1, 1, 1))

        val automaton = build(numStates = 2, initial = listOf(0), accepting = setOf(1), *edges)

        assertThat(automaton.edges()).containsExactly(*edges)
        assertThat(automaton.initialStates).containsExactly(0)
        assertThat(automaton.acceptingStates()).containsExactly(1)
    }

    @Test
    fun statesOffThePathsFromStartToEndAreDroppedAndTheOthersMoveUp() {
        // Nothing leads to state 0, and state 2 leads nowhere.
        val automaton = build(
            numStates = 4, initial = listOf(1), accepting = setOf(0, 3),
            Edge(0, 0, 3), Edge(1, 0, 2), Edge(1, 1, 3), Edge(3, 0, 2), Edge(3, 1, 1),
        )

        assertThat(automaton.edges()).containsExactly(Edge(0, 1, 1), Edge(1, 1, 0))
        assertThat(automaton.initialStates).containsExactly(0)
        assertThat(automaton.acceptingStates()).containsExactly(1)
    }

    @Test
    fun initialStatesThatLeadNowhereAreDropped() {
        val automaton = build(numStates = 3, initial = listOf(0, 1), accepting = setOf(2), Edge(1, 0, 2))

        assertThat(automaton.initialStates).containsExactly(0)
        assertThat(automaton.edges()).containsExactly(Edge(0, 0, 1))
    }

    @Test
    fun theAutomatonIsEmptyIfNoAcceptingStateCanBeReached() {
        assertThat(build(numStates = 2, initial = listOf(0), accepting = setOf(1)).isEmpty).isTrue()
        assertThat(build(numStates = 1, initial = listOf(0), accepting = emptySet(), Edge(0, 0, 0)).isEmpty).isTrue()
    }

    @Test
    fun allMemoryIsReturnedWhenTheAutomatonIsBuilt() {
        build(numStates = 3, initial = listOf(0), accepting = setOf(1), Edge(0, 0, 1), Edge(0, 1, 2))

        assertThat(ctx.automatonBudget.usedBytes).isZero()
    }

    @Test
    fun theNumberOfEdgesIsLimited() {
        val builder = AutomatonBuilder(ctx)
        builder.startState(accepts = true)

        assertThatThrownBy { for (edge in 0..ctx.limits.maxNfaTransitions) builder.addEdge(minterm = 0, target = 0) }
            .isInstanceOfSatisfying(RegexLimitExceededException::class.java) { e ->
                assertThat(e.limitName).isEqualTo("nfaTransitions")
                assertThat(e.limit).isEqualTo(ctx.limits.maxNfaTransitions)
            }
    }

    private fun build(numStates: Int, initial: List<Int>, accepting: Set<Int>, vararg edges: Edge): Automaton {
        val builder = AutomatonBuilder(ctx)
        for (state in 0 until numStates) {
            builder.startState(accepts = state in accepting)
            edges.filter { edge -> edge.from == state }.forEach { edge -> builder.addEdge(edge.minterm, edge.to) }
        }
        return builder.build(initial.toIntArray())
    }
}
