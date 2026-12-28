package art.galushko.deregex.internal.automaton

import art.galushko.deregex.internal.charset.OrderingSegment
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class MintermOrderIndexTest {
    /** The characters in generation order are `x y z`, `p`, and `a b`. The first and the last three are in minterm 1. */
    private val index = MintermOrderIndex(
        mintermCount = 2,
        segments = listOf(segment(minterm = 1, 'x', count = 3), segment(minterm = 0, 'p', count = 1), segment(minterm = 1, 'a', count = 2)),
    )

    @Test
    fun mintermsAreOrderedByTheirFirstCharacters() {
        assertThat(index.canonicalOrder).containsExactly(1, 0)
        assertThat(index.firstCodePoints).containsExactly('p'.code, 'x'.code)
    }

    @Test
    fun charactersOfAMintermAreCountedUpToASegment() {
        assertThat((0..3).map { segment -> index.charactersBefore(segment, minterm = 1) }).containsExactly(0, 3, 3, 5)
        assertThat((0..3).map { segment -> index.charactersBefore(segment, minterm = 0) }).containsExactly(0, 0, 1, 1)
    }

    @Test
    fun positionsCountTheCharactersOfAllMinterms() {
        assertThat((0..6).map(index::segmentAt)).containsExactly(0, 0, 0, 1, 2, 2, 3)
        assertThat((0..3).map(index::segmentStart)).containsExactly(0, 3, 4, 6)
    }

    private fun segment(minterm: Int, start: Char, count: Int): OrderingSegment = OrderingSegment(minterm, start.code, count, utf16Width = 1)
}
