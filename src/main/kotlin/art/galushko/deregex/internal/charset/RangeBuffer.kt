package art.galushko.deregex.internal.charset

import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.internal.limits.RangeBudget

/**
 * Collects the ranges of a new [CodePointRangeSet] in ascending order. The array that it grows is paid for from [budget]
 * before it is allocated.
 */
internal class RangeBuffer private constructor(private val budget: RangeBudget) {
    /** The first and the last code point of each range in turn, with unused space behind [count] ranges. */
    private var bounds: IntArray = IntArray(0)
    private var count: Int = 0

    private val capacity: Int
        get() = bounds.size / 2

    fun append(start: Int, end: Int) {
        budget.checkIntervals(count + 1)
        if (count == capacity) {
            grow()
        }
        bounds[2 * count] = start
        bounds[2 * count + 1] = end
        count++
    }

    /** Appends a range that may overlap or touch the last one, in which case the last one becomes longer. */
    fun appendOrExtend(start: Int, end: Int) {
        val last = 2 * count - 1
        if (count > 0 && start <= bounds[last] + 1) {
            bounds[last] = maxOf(bounds[last], end)
        } else {
            append(start, end)
        }
    }

    private fun finish(): IntArray {
        if (count < capacity) {
            resize(count)
        }
        return bounds
    }

    private fun grow() {
        val desired = if (capacity == 0) INITIAL_CAPACITY else capacity + maxOf(1, capacity / 2)
        val affordable = budget.remainingBytes / BYTES_PER_RANGE
        val allowed = minOf(desired.toLong(), budget.maxIntervals.toLong(), affordable)
        resize(maxOf(count + 1, allowed.toInt()))
    }

    /** Reserves the new array before it releases the old one, because both exist while the ranges are copied. */
    private fun resize(newCapacity: Int) {
        budget.reserve(newCapacity * BYTES_PER_RANGE)
        val resized = bounds.copyOf(2 * newCapacity)
        release()
        bounds = resized
    }

    private fun release() {
        budget.release(capacity * BYTES_PER_RANGE)
    }

    companion object {
        private const val INITIAL_CAPACITY: Int = 8
        private const val BYTES_PER_RANGE: Long = 2L * Int.SIZE_BYTES

        /** Returns the bounds of the ranges that [fill] appends. Nothing stays reserved for them if a limit is exceeded. */
        inline fun build(budget: RangeBudget, fill: (RangeBuffer) -> Unit): IntArray {
            val buffer = RangeBuffer(budget)
            try {
                fill(buffer)
                return buffer.finish()
            } catch (exceeded: RegexLimitExceededException) {
                buffer.release()
                throw exceeded
            }
        }
    }
}
