package art.galushko.deregex.internal.charset

import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.internal.limits.ByteBudget
import art.galushko.deregex.internal.limits.RangeBudget
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatExceptionOfType
import org.junit.jupiter.api.Test

class RangeBufferTest {
    @Test
    fun rangeThatOverlapsOrTouchesTheLastOneExtendsIt() {
        val bounds = RangeBuffer.build(RangeBudget.UNLIMITED) { buffer ->
            buffer.appendOrExtend(start = 1, end = 5)
            buffer.appendOrExtend(start = 2, end = 3)
            buffer.appendOrExtend(start = 6, end = 8)
            buffer.appendOrExtend(start = 10, end = 11)
        }

        assertThat(bounds).containsExactly(1, 8, 10, 11)
    }

    @Test
    fun onlyTheResultStaysReserved() {
        val memory = memoryFor(ranges = 100)

        val bounds = buildSingles(count = 9, memory)

        assertThat(bounds).hasSize(18)
        assertThat(memory.usedBytes).isEqualTo(9 * BYTES_PER_RANGE)
    }

    @Test
    fun growsByWhatIsLeftIfMemoryIsShort() {
        // An array for 8 ranges is full, and there is space for a new one with 9, but not for one with 12.
        val memory = memoryFor(ranges = 8 + 9)

        assertThat(buildSingles(count = 9, memory)).hasSize(18)
        assertThat(memory.usedBytes).isEqualTo(9 * BYTES_PER_RANGE)
    }

    @Test
    fun nothingStaysReservedIfMemoryRunsOut() {
        val memory = memoryFor(ranges = 8 + 8)

        assertThatExceptionOfType(RegexLimitExceededException::class.java)
            .isThrownBy { buildSingles(count = 9, memory) }
            .satisfies({ exceeded -> assertThat(exceeded.limitName).isEqualTo("rangeMemory") })
        assertThat(memory.usedBytes).isZero()
    }

    @Test
    fun nothingStaysReservedIfThereAreTooManyRanges() {
        val memory = memoryFor(ranges = 100)

        assertThat(buildSingles(count = 4, memory, maxIntervals = 4)).hasSize(8)
        memory.release(memory.usedBytes)
        assertThatExceptionOfType(RegexLimitExceededException::class.java)
            .isThrownBy { buildSingles(count = 5, memory, maxIntervals = 4) }
            .satisfies({ exceeded -> assertThat(exceeded.limitName).isEqualTo("rangeIntervals") })
        assertThat(memory.usedBytes).isZero()
    }

    private fun memoryFor(ranges: Int): ByteBudget = ByteBudget("p", "rangeMemory", ranges * BYTES_PER_RANGE)

    private fun buildSingles(count: Int, memory: ByteBudget, maxIntervals: Int = 1_000): IntArray =
        RangeBuffer.build(RangeBudget("p", maxIntervals, memory, work = null)) { buffer ->
            repeat(count) { i -> buffer.append(start = 2 * i, end = 2 * i) }
        }

    private companion object {
        private const val BYTES_PER_RANGE: Long = 2L * Int.SIZE_BYTES
    }
}
