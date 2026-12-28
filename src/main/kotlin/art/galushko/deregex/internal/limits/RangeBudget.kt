package art.galushko.deregex.internal.limits

import art.galushko.deregex.RegexLimitExceededException

/**
 * What building code point sets may cost: [maxIntervals] for a single set, [memory] for all sets of a compilation
 * together, and [work] for the steps spent on merging them.
 */
internal class RangeBudget(
    private val pattern: String,
    val maxIntervals: Int,
    private val memory: ByteBudget?,
    private val work: WorkBudget?,
) {
    val remainingBytes: Long
        get() = memory?.remainingBytes ?: Long.MAX_VALUE

    fun reserve(bytes: Long) {
        memory?.reserve(bytes)
    }

    fun release(bytes: Long) {
        memory?.release(bytes)
    }

    fun charge(steps: Long) {
        work?.charge(steps)
    }

    /** Throws if a set may not have [count] intervals. */
    fun checkIntervals(count: Int) {
        if (count > maxIntervals) {
            throw RegexLimitExceededException.create(pattern, "rangeIntervals", maxIntervals.toLong())
        }
    }

    companion object {
        /** No set has more intervals than there are code points. */
        private const val CODE_POINT_COUNT: Int = 0x110000

        /** For the fixed sets of the library itself, which are not charged to any pattern. */
        val UNLIMITED: RangeBudget = RangeBudget(pattern = "", CODE_POINT_COUNT, memory = null, work = null)
    }
}
