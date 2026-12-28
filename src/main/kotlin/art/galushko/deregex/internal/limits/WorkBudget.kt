package art.galushko.deregex.internal.limits

import art.galushko.deregex.RegexLimitExceededException

/**
 * Number of steps that one call may take. Every loop whose length depends on the pattern charges its steps here, so
 * no pattern can keep a thread busy for long.
 */
internal class WorkBudget private constructor(
    private val pattern: String,
    private val limit: Long,
    private val parent: WorkBudget?,
) {
    constructor(pattern: String, limit: Long) : this(pattern, limit, parent = null)

    var used: Long = 0L
        private set

    fun charge(steps: Long) {
        if (!tryCharge(steps)) {
            throw RegexLimitExceededException.create(pattern, "workSteps", limit)
        }
    }

    private fun tryCharge(steps: Long): Boolean {
        if (steps > limit - used || (parent != null && !parent.tryCharge(steps))) {
            return false
        }
        used += steps
        return true
    }

    /** Allows [limit] steps again, for the next of several results that are limited one by one. */
    fun restart() {
        used = 0L
    }

    /** Budget for an optional step, which may use up to [maxSteps] but has to leave [reserved] steps of this one. */
    fun limitedTo(maxSteps: Long, reserved: Long): WorkBudget =
        WorkBudget(pattern, minOf(maxSteps, maxOf(0L, limit - used - reserved)), parent = this)
}
