package art.galushko.deregex.internal.collections

import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.internal.limits.ByteBudget
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class StateSetTest {
    private val budget = ByteBudget("p", "memory", limitBytes = 10_000)
    private val states = StateSet(capacity = 100, budget)

    @Test
    fun listsEachStateOnceInTheOrderOfArrival() {
        val isNew = listOf(7, 3, 7, 99, 3, 0).map(states::add)

        assertThat(isNew).containsExactly(true, true, false, true, false, true)
        assertThat((0 until states.size).map(states::getAt)).containsExactly(7, 3, 99, 0)
        assertThat(states.toSortedArray()).containsExactly(0, 3, 7, 99)
    }

    @Test
    fun canBeFilledAgain() {
        states.add(5)
        states.clear()

        assertThat(states.size).isZero()
        assertThat(states.add(5)).isTrue()
    }

    @Test
    fun aStateThatDidNotFitIsNotAMember() {
        // 26 bytes tell which of the 200 states are members. The rest holds the first 16 states.
        val small = StateSet(capacity = 200, ByteBudget("p", "memory", limitBytes = 26 + 64))
        repeat(16) { state -> small.add(state) }

        repeat(2) {
            assertThatThrownBy { small.add(16) }.isInstanceOf(RegexLimitExceededException::class.java)
        }
        assertThat(small.size).isEqualTo(16)
    }

    @Test
    fun returnsItsBytes() {
        repeat(100) { state -> states.add(state) }

        states.release()

        assertThat(budget.usedBytes).isZero()
    }
}
