package art.galushko.deregex.internal.collections

import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.internal.limits.ByteBudget
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.util.Random

class LongIdMapTest {
    private val budget = ByteBudget("p", "memory", limitBytes = 1_000_000)
    private val map = LongIdMap(budget)

    @Test
    fun numbersKeysInTheOrderOfArrival() {
        val random = Random(1)
        val keys = (List(20_000) { random.nextLong() } + listOf(0L, -1L, Long.MIN_VALUE, Long.MAX_VALUE)).distinct()

        keys.forEach(map::add)

        assertThat(map.size).isEqualTo(keys.size)
        assertThat(keys.indices.map(map::keyAt)).isEqualTo(keys)
        assertThat(keys.map(map::idOf)).isEqualTo(keys.indices.toList())
    }

    @Test
    fun doesNotKnowOtherKeys() {
        assertThat(map.idOf(0L)).isEqualTo(LongIdMap.NONE)

        (0L until 1_000L).forEach { key -> map.add(key * 2) }

        assertThat((0L until 1_000L).map { key -> map.idOf(key * 2 + 1) }).containsOnly(LongIdMap.NONE)
    }

    @Test
    fun needsAtMostSixteenBytesForAKey() {
        val exact = LongIdMap(ByteBudget("p", "memory", limitBytes = 16L * 4_096))

        (0L until 4_096L).forEach(exact::add)

        assertThat(exact.size).isEqualTo(4_096)
        assertThatThrownBy { exact.add(4_096L) }.isInstanceOf(RegexLimitExceededException::class.java)
    }

    @Test
    fun returnsItsBytes() {
        (0L until 5_000L).forEach(map::add)

        map.release()

        assertThat(budget.usedBytes).isZero()
        assertThat(map.idOf(1L)).isEqualTo(LongIdMap.NONE)
    }
}
