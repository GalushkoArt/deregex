package art.galushko.deregex.internal

import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.internal.charset.CodePointRangeSet
import art.galushko.deregex.internal.limits.ByteBudget
import art.galushko.deregex.internal.limits.InternalLimits
import art.galushko.deregex.internal.limits.RangeBudget
import art.galushko.deregex.internal.limits.WorkBudget

/** What all stages of one compilation share: the pattern, the options, and the budgets that they draw from. */
internal class CompileContext(
    val pattern: String,
    val options: RegexOptions,
    val limits: InternalLimits = InternalLimits(options),
    val workBudget: WorkBudget = WorkBudget(pattern, limits.maxWorkSteps),
    /**
     * Pays for everything large that is alive at the same time: the syntax tree, the automata, and the arrays of the
     * state search in progress, which returns the bytes when it is done.
     */
    val automatonBudget: ByteBudget = ByteBudget(pattern, "nfaMemory", limits.maxNfaMemoryBytes),
) {
    val rangeBudget: RangeBudget =
        RangeBudget(pattern, limits.maxRangeIntervals, ByteBudget(pattern, "rangeMemory", limits.maxRangeMemoryBytes), workBudget)

    /** The characters that generated strings are made of unless the pattern asks for others. */
    val universe: CodePointRangeSet by lazy(LazyThreadSafetyMode.NONE) {
        options.charUniverse.codePoints.also { set ->
            rangeBudget.checkIntervals(set.intervalCount)
            rangeBudget.reserve(set.retainedBytes)
        }
    }

    /** The configured replacement for the characters of `\s`, or `null` for those of the dialect. */
    val customSpace: CodePointRangeSet? by lazy(LazyThreadSafetyMode.NONE) {
        options.customSpace?.also { set -> rangeBudget.checkIntervals(set.intervalCount) }
    }

    /** Throws under the name [limitName] if [count] is more than [limit]. */
    fun checkLimit(limitName: String, count: Long, limit: Long) {
        if (count > limit) {
            throw RegexLimitExceededException.create(pattern, limitName, limit)
        }
    }
}
