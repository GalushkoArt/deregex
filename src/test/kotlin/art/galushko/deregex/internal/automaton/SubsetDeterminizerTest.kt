package art.galushko.deregex.internal.automaton

import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.RegexOptions
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class SubsetDeterminizerTest {
    /** Accepts the strings whose last character but one has minterm 0. */
    private val lastButOne = automatonOf(
        3, initial = listOf(0), accepting = setOf(2),
        Edge(0, 0, 0), Edge(0, 0, 1), Edge(0, 1, 0), Edge(1, 0, 2), Edge(1, 1, 2),
    )

    @Test
    fun theStatesAreTheSetsOfStatesThatTheSameInputLeadsTo() {
        val automaton = SubsetDeterminizer.determinize(contextOf(), lastButOne)

        // In the order of discovery: {0}, {0, 1}, {0, 1, 2}, and {0, 2}.
        assertThat(automaton.edges()).containsExactly(
            Edge(0, 0, 1), Edge(0, 1, 0),
            Edge(1, 0, 2), Edge(1, 1, 3),
            Edge(2, 0, 2), Edge(2, 1, 3),
            Edge(3, 0, 1), Edge(3, 1, 0),
        )
        assertThat(automaton.acceptingStates()).containsExactly(2, 3)
        assertThat(automaton.isDeterministic()).isTrue()
    }

    @Test
    fun severalInitialStatesBecomeOne() {
        val automaton = SubsetDeterminizer.determinize(
            contextOf(),
            automatonOf(3, initial = listOf(0, 1), accepting = setOf(2), Edge(0, 0, 2), Edge(1, 1, 2)),
        )

        assertThat(automaton.initialStates).containsExactly(0)
        assertThat(automaton.edges()).containsExactly(Edge(0, 0, 1), Edge(0, 1, 1))
    }

    @Test
    fun aDeterministicAutomatonIsReturnedAsItIs() {
        val automaton = automatonOf(2, initial = listOf(0), accepting = setOf(1), Edge(0, 0, 1))

        assertThat(SubsetDeterminizer.determinize(contextOf(), automaton)).isSameAs(automaton)
        assertThat(SubsetDeterminizer.determinize(contextOf(), Automaton.EMPTY).isEmpty).isTrue()
    }

    @Test
    fun theNumberOfStatesIsLimited() {
        val ctx = contextOf(RegexOptions.builder().maxStates(3).build())

        assertThatThrownBy { SubsetDeterminizer.determinize(ctx, lastButOne) }
            .isInstanceOfSatisfying(RegexLimitExceededException::class.java) { e ->
                assertThat(e.limitName).isEqualTo("states")
                assertThat(e.limit).isEqualTo(3L)
            }
        assertThat(ctx.automatonBudget.usedBytes).isZero()
    }

    @Test
    fun anOptionalDeterminizationReturnsNothingIfItRunsIntoALimit() {
        val tooFew = contextOf(RegexOptions.builder().maxStates(3).build())
        val enough = contextOf(RegexOptions.builder().maxStates(4).build())

        assertThat(SubsetDeterminizer.determinizeOrNull(tooFew, lastButOne, maxOutputLength = 10)).isNull()
        assertThat(SubsetDeterminizer.determinizeOrNull(enough, lastButOne, maxOutputLength = 10)?.numStates).isEqualTo(4)
    }
}
