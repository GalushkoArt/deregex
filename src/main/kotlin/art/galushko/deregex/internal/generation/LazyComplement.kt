package art.galushko.deregex.internal.generation

import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.UnsupportedRegexFeatureException
import art.galushko.deregex.internal.compiler.CompiledPattern
import art.galushko.deregex.internal.limits.WorkBudget

/** The [Complement] of a pattern, which is built on first use and shared by all threads and length bounds. */
internal class LazyComplement(private val compiled: CompiledPattern) {
    @Volatile
    private var outcome: Outcome? = null

    /** Bytes of the complement, or 0 while there is none. */
    fun estimatedBytes(): Long = (outcome as? Outcome.Built)?.complement?.estimatedBytes() ?: 0L

    /**
     * Returns the complement, or fails in the same way as the first attempt to build it. Each call is charged for the
     * build, so whether a call hits the work limit does not depend on the calls before it.
     */
    fun get(workBudget: WorkBudget): Complement {
        val known = outcome ?: synchronized(this) {
            outcome ?: build(workBudget).let { built ->
                outcome = built
                return built.get()
            }
        }
        return known.get().also { complement -> workBudget.charge(complement.workSteps) }
    }

    private fun build(workBudget: WorkBudget): Outcome =
        try {
            Outcome.Built(Complement.of(compiled, workBudget))
        } catch (e: RegexLimitExceededException) {
            Outcome.Failed { RegexLimitExceededException.create(e.pattern, e.limitName, e.limit) }
        } catch (e: UnsupportedRegexFeatureException) {
            Outcome.Failed { UnsupportedRegexFeatureException.create(e.pattern, e.index, e.feature) }
        }

    private sealed interface Outcome {
        fun get(): Complement

        class Built(val complement: Complement) : Outcome {
            override fun get(): Complement = complement
        }

        /** Makes a new exception for each call, whose stack trace belongs to that call. */
        class Failed(private val newException: () -> Exception) : Outcome {
            override fun get(): Complement = throw newException()
        }
    }
}
