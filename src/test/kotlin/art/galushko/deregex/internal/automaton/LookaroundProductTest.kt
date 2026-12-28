package art.galushko.deregex.internal.automaton

import art.galushko.deregex.internal.normalizer.PinnedLookaround
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class LookaroundProductTest {
    @Test
    fun anInputHasToStartWithAMatchOfALookahead() {
        assertThat(matches("[ab]{2}", lookahead("a"))).containsExactly("aa", "ab")
        assertThat(matches("[ab]{2}", lookahead("a", positive = false))).containsExactly("ba", "bb")
    }

    @Test
    fun anInputHasToEndWithAMatchOfALookbehind() {
        assertThat(matches("[ab]{2}", lookbehind("a"))).containsExactly("aa", "ba")
        assertThat(matches("[ab]{2}", lookbehind("ab", positive = false))).containsExactly("aa", "ba", "bb")
    }

    @Test
    fun severalLookaroundsHaveToHoldTogether() {
        assertThat(matches("[ab]{0,3}", lookahead("[ab]*a"), lookahead("[ab]*b"), lookbehind("ab", positive = false)))
            .containsExactly("ba", "aba", "abb", "baa", "bba")
    }

    @Test
    fun aLookaheadCanHaveAssertions() {
        assertThat(matches("[ab]{1,2}", lookahead("a$"))).containsExactly("a")
        assertThat(matches("[ab]{1,2}", lookahead("a$", positive = false))).containsExactly("b", "aa", "ab", "ba", "bb")
    }

    @Test
    fun nothingIsLeftIfALookaroundCannotMatch() {
        assertThat(matches("[ab]{2}", lookahead("[^\\x00-\\x{10FFFF}]"))).isEmpty()
        assertThat(matches("[ab]{2}", lookahead("[^\\x00-\\x{10FFFF}]", positive = false))).containsExactly("aa", "ab", "ba", "bb")
    }

    @Test
    fun aConditionOnTheLengthKeepsTheAutomaton() {
        val small = SmallPattern("[ab]*", domain = "ab")
        val body = small.compileWithGlushkov()

        val restricted = LookaroundProduct(small.ctx, small.domainSet, small.alphabet)
            .intersectAll(listOf(lookahead("[ab]{2,5}$"), lookahead("[ab]{3,9}$"))) { body }

        assertThat(restricted.automaton).isSameAs(body)
        assertThat(restricted.matchLengths).isEqualTo(3..5)
    }

    @Test
    fun aConditionOnTheLengthCanAlsoRestrictTheCharacters() {
        assertThat(matches("[ab]*", lookahead("a{1,2}$"))).containsExactly("a", "aa")
    }

    @Test
    fun conditionsOnTheLengthCanExcludeEachOther() {
        assertThat(matches("[ab]*", lookahead("[ab]{3}$"), lookahead("[ab]{1,2}$"))).isEmpty()
    }

    @Test
    fun charactersThatADollarCanSkipAreNotCounted() {
        assertThat(matches("a+\n?", lookahead("a{1,2}$"), domain = "a\n")).containsExactly("a", "aa", "a\n", "aa\n")
    }

    @Test
    fun allMemoryIsReturnedAfterTheProduct() {
        val lookarounds = listOf(lookahead("[ab]*a"), lookahead("a$", positive = false), lookbehind("b"))
        val small = SmallPattern("[ab]*", domain = "ab", lookarounds = lookarounds)
        val bytesBefore = small.ctx.automatonBudget.usedBytes

        LookaroundProduct(small.ctx, small.domainSet, small.alphabet).intersectAll(lookarounds, small::compileWithGlushkov)

        assertThat(small.ctx.automatonBudget.usedBytes).isEqualTo(bytesBefore)
    }

    private fun matches(pattern: String, vararg lookarounds: PinnedLookaround, domain: String = "ab"): List<String> {
        val small = SmallPattern(pattern, domain, lookarounds = lookarounds.asList())
        val restricted = LookaroundProduct(small.ctx, small.domainSet, small.alphabet)
            .intersectAll(lookarounds.asList(), small::compileWithGlushkov)
        return small.language(restricted.automaton, maxLength = 3).filter { text -> text.length in restricted.matchLengths }
    }

    private fun lookahead(pattern: String, positive: Boolean = true): PinnedLookaround =
        PinnedLookaround(SmallPattern(pattern, domain = "ab").body, positive, lookahead = true)

    private fun lookbehind(pattern: String, positive: Boolean = true): PinnedLookaround =
        PinnedLookaround(SmallPattern(pattern, domain = "ab").body, positive, lookahead = false)
}
