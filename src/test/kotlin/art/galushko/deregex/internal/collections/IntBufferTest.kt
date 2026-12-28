package art.galushko.deregex.internal.collections

import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.internal.limits.ByteBudget
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class IntBufferTest {
    private fun bufferOf(vararg values: Int): IntBuffer = IntBuffer().also { buffer -> values.forEach(buffer::add) }

    @Test
    fun keepsTheOrderWhileItGrows() {
        val buffer = IntBuffer(initialCapacity = 0)
        val expected = (0 until 1_000).map { i -> i * 7 }

        expected.forEach(buffer::add)

        assertThat(buffer.size).isEqualTo(1_000)
        assertThat(buffer.toArray()).containsExactly(*expected.toIntArray())
        assertThat(buffer.getAt(999)).isEqualTo(6_993)
    }

    @Test
    fun removesFromTheEnd() {
        val buffer = bufferOf(1, 2, 3, 4)

        assertThat(buffer.removeLast()).isEqualTo(4)
        buffer.truncate(1)

        assertThat(buffer.toArray()).containsExactly(1)
        assertThatThrownBy { buffer.truncate(2) }.isInstanceOf(IllegalStateException::class.java)
        buffer.clear()
        assertThatThrownBy { buffer.removeLast() }.isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun replacesAValue() {
        val buffer = bufferOf(1, 2, 3)

        buffer.setAt(1, 9)

        assertThat(buffer.toArray()).containsExactly(1, 9, 3)
    }

    @Test
    fun sortsAndDropsRepeatedValues() {
        val buffer = bufferOf(3, 1, 3, 2, 1, 1)

        buffer.sortDistinct()

        assertThat(buffer.toArray()).containsExactly(1, 2, 3)
    }

    @Test
    fun paysForItsArrayAndReturnsTheBytes() {
        val budget = ByteBudget("p", "memory", limitBytes = 10_000)
        val buffer = IntBuffer(budget)

        repeat(1_000, buffer::add)
        assertThat(budget.usedBytes).isBetween(4_000, 6_100)

        buffer.release()
        assertThat(budget.usedBytes).isZero()
        buffer.add(5)
        assertThat(buffer.toArray()).containsExactly(5)
    }

    @Test
    fun aDetachedArrayStaysCharged() {
        val budget = ByteBudget("p", "memory", limitBytes = 10_000)
        val buffer = IntBuffer(budget)
        repeat(100, buffer::add)

        val detached = buffer.detach()

        assertThat(detached).hasSize(100)
        assertThat(budget.usedBytes).isEqualTo(400)
        assertThat(buffer.size).isZero()
    }

    @Test
    fun usesTheLastBytesOfItsBudgetBeforeItFails() {
        // 64 bytes for the first 16 values. While it grows, the old and the new array count.
        val budget = ByteBudget("p", "memory", limitBytes = 64 + 80)
        val buffer = IntBuffer(budget)

        repeat(20, buffer::add)

        assertThatThrownBy { buffer.add(20) }.isInstanceOf(RegexLimitExceededException::class.java)
        assertThat(buffer.toArray()).containsExactly(*IntArray(20) { i -> i })
    }
}
