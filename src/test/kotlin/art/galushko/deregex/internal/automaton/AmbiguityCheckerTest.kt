package art.galushko.deregex.internal.automaton

import art.galushko.deregex.RegexOptions
import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.limits.WorkBudget
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class AmbiguityCheckerTest {
    @Test
    fun aDeterministicAutomatonIsUnambiguous() {
        val automaton = automatonOf(
            2, initial = listOf(0), accepting = setOf(1),
            Edge(0, A, 1), Edge(0, B, 1), Edge(1, A, 1),
        )

        assertThat(AmbiguityChecker.check(contextOf(), automaton)).isEqualTo(Ambiguity.UNAMBIGUOUS)
    }

    @Test
    fun anAutomatonWithoutStatesIsUnambiguous() {
        assertThat(AmbiguityChecker.check(contextOf(), Automaton.EMPTY)).isEqualTo(Ambiguity.UNAMBIGUOUS)
    }

    @Test
    fun pathsThatSeparateAreUnambiguousIfTheyGoOnWithDifferentCharacters() {
        val automaton = automatonOf(
            4, initial = listOf(0), accepting = setOf(3),
            Edge(0, A, 1), Edge(0, A, 2), Edge(1, A, 3), Edge(2, B, 3),
        )

        assertThat(AmbiguityChecker.check(contextOf(), automaton)).isEqualTo(Ambiguity.UNAMBIGUOUS)
    }

    @Test
    fun pathsThatSeparateAndMeetAgainAreAmbiguous() {
        val automaton = automatonOf(
            4, initial = listOf(0), accepting = setOf(3),
            Edge(0, A, 1), Edge(0, A, 2), Edge(1, B, 3), Edge(2, B, 3),
        )

        assertThat(AmbiguityChecker.check(contextOf(), automaton)).isEqualTo(Ambiguity.AMBIGUOUS)
    }

    @Test
    fun pathsThatEndInTwoAcceptingStatesAreAmbiguous() {
        val automaton = automatonOf(
            3, initial = listOf(0), accepting = setOf(1, 2),
            Edge(0, A, 1), Edge(0, A, 2),
        )

        assertThat(AmbiguityChecker.check(contextOf(), automaton)).isEqualTo(Ambiguity.AMBIGUOUS)
    }

    @Test
    fun pathsFromTwoInitialStatesCanBeAmbiguous() {
        val automaton = automatonOf(
            3, initial = listOf(0, 1), accepting = setOf(2),
            Edge(0, A, 2), Edge(1, A, 2),
        )

        assertThat(AmbiguityChecker.check(contextOf(), automaton)).isEqualTo(Ambiguity.AMBIGUOUS)
    }

    @Test
    fun pathsCanSeparateFarBehindTheStartAndMeetAfterALoop() {
        val automaton = automatonOf(
            5, initial = listOf(0), accepting = setOf(4),
            Edge(0, B, 1), Edge(1, A, 2), Edge(1, A, 3), Edge(2, A, 2), Edge(2, B, 4), Edge(3, A, 3), Edge(3, B, 4),
        )

        assertThat(AmbiguityChecker.check(contextOf(), automaton)).isEqualTo(Ambiguity.AMBIGUOUS)
    }

    @Test
    fun theAnswerIsUnknownIfThereIsNoWorkLeftForTheSearch() {
        val automaton = automatonOf(
            3, initial = listOf(0), accepting = setOf(1, 2),
            Edge(0, A, 1), Edge(0, A, 2),
        )
        val ctx = CompileContext("", RegexOptions.DEFAULT, workBudget = WorkBudget("", limit = 100L))

        assertThat(AmbiguityChecker.check(ctx, automaton)).isEqualTo(Ambiguity.UNKNOWN)
        assertThat(ctx.workBudget.used).isZero()
    }

    private companion object {
        const val A: Int = 0
        const val B: Int = 1
    }
}
