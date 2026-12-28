package art.galushko.deregex.internal.collections

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class IntPairTest {
    @Test
    fun bothNumbersComeBack() {
        val pair = IntPair(Int.MAX_VALUE, 7)

        assertThat(pair.first).isEqualTo(Int.MAX_VALUE)
        assertThat(pair.second).isEqualTo(7)
        assertThat(IntPair(pair.packed)).isEqualTo(pair)
        assertThat(IntPair(1, -1).first).isEqualTo(1)
        assertThat(IntPair(1, -1).second).isEqualTo(-1)
    }

    @Test
    fun thePackedFormSortsByTheFirstNumberAndThenByTheSecond() {
        val sorted =
            listOf(IntPair(0, 0), IntPair(0, Int.MAX_VALUE), IntPair(1, 0), IntPair(1, 2), IntPair(Int.MAX_VALUE, 0))

        assertThat(sorted.map { pair -> pair.packed }).isSorted()
    }
}
