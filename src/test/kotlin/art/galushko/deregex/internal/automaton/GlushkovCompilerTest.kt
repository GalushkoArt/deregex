package art.galushko.deregex.internal.automaton

import art.galushko.deregex.RegexLimitExceededException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class GlushkovCompilerTest {
    /** The expected strings are all matches of up to four characters. A dash stands for the empty string. */
    @ParameterizedTest
    @CsvSource(
        "ab, ab",
        "a|bb, a bb",
        "a?b, b ab",
        "'a{1,3}', a aa aaa",
        "'a{2,}', aa aaa aaaa",
        "a{0}, -",
        "(?:ab)*, - ab abab",
        "'(?:a|b){0,2}', - a b aa ab ba bb",
        "(?:a?b?){2}, - a b aa ab ba bb aab aba abb bab abab",
        "(?:|a)b, b ab",
        "(?:a*)*b, b ab aab aaab",
    )
    fun theAutomatonAcceptsWhatThePatternMatches(pattern: String, expected: String) {
        val small = SmallPattern(pattern, domain = "ab")

        assertThat(small.language(small.compileWithGlushkov(), maxLength = 4))
            .containsExactlyInAnyOrderElementsOf(expected.split(' ').map { text -> if (text == "-") "" else text })
    }

    @Test
    fun thereIsOneStateForTheStartAndOneForEachPlaceThatReadsACharacter() {
        val automaton = SmallPattern("a{1,3}", domain = "ab").compileWithGlushkov()

        assertThat(automaton.edges().map { edge -> edge.from to edge.to }).containsExactly(0 to 1, 1 to 2, 2 to 3)
        assertThat(automaton.acceptingStates()).containsExactly(1, 2, 3)
    }

    @Test
    fun aBoundedRepeatHasOnlyOnePathForEachString() {
        val small = SmallPattern("(?:ab?){1,30}", domain = "ab")

        assertThat(AmbiguityChecker.check(small.ctx, small.compileWithGlushkov())).isEqualTo(Ambiguity.UNAMBIGUOUS)
    }

    @Test
    fun anItemThatMatchesNothingLeavesAnEmptyAutomaton() {
        assertThat(SmallPattern("a[^\\x00-\\x{10FFFF}]b", domain = "ab").compileWithGlushkov().isEmpty).isTrue()
    }

    @Test
    fun theNumberOfStatesIsLimited() {
        val small = SmallPattern("a{40000}", domain = "a")

        assertThatThrownBy { small.compileWithGlushkov() }
            .isInstanceOfSatisfying(RegexLimitExceededException::class.java) { e -> assertThat(e.limitName).isEqualTo("nfaStates") }
    }

    @Test
    fun theNumberOfEdgesIsLimited() {
        val small = SmallPattern("(?:a?){2000}", domain = "a")

        assertThatThrownBy { small.compileWithGlushkov() }
            .isInstanceOfSatisfying(RegexLimitExceededException::class.java) { e -> assertThat(e.limitName).isEqualTo("nfaTransitions") }
    }

    @Test
    fun allMemoryIsReturnedWhenTheAutomatonIsBuilt() {
        val small = SmallPattern("(?:ab?){1,30}", domain = "ab")
        val usedByTree = small.ctx.automatonBudget.usedBytes

        small.compileWithGlushkov()

        assertThat(small.ctx.automatonBudget.usedBytes).isEqualTo(usedByTree)
    }
}
