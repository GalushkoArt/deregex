package art.galushko.deregex.internal.limits

import art.galushko.deregex.RegexOptions

/**
 * Limits of a compilation and of the calls on its result. Some are options of the caller, some grow with them, and
 * the rest are fixed. `docs/limits.md` describes them for users.
 */
internal class InternalLimits(options: RegexOptions) {
    val maxPatternLength: Int = options.maxPatternLength

    /** Bounds the recursion of the stages that build an automaton, so that they work on small stacks. */
    val maxAstDepth: Int = 128
    val maxAstMemoryBytes: Long = 10 * MIB

    /** Intervals in one set of code points. */
    val maxRangeIntervals: Int = 32_768
    val maxRangeMemoryBytes: Long = 4 * MIB
    val maxMinterms: Int = 2_048
    val maxLeftContexts: Int = 256

    val maxNfaStates: Int =
        maxOf(options.maxStates, options.maxOutputLength + STATES_BESIDES_OUTPUT, 32_768).coerceAtMost(131_072)
    val maxNfaTransitions: Long = transitionsFor(maxNfaStates)

    /** Bytes of everything that is alive at the same time while an automaton is built. */
    val maxNfaMemoryBytes: Long = 16 * MIB

    /** Pairs of states that the search for ambiguity may visit before it gives up. */
    val maxAmbiguityPairs: Int = (options.maxStates * 4L).coerceAtMost(262_144L).toInt()
    val maxAmbiguityMemoryBytes: Long = 4 * MIB

    val maxDfaStates: Int = options.maxStates
    val maxDfaTransitions: Long = transitionsFor(options.maxStates)
    val maxSubsetStorageBytes: Long = 4 * MIB

    /** States of the product of a pattern and one of its lookarounds. */
    val maxProductStates: Int = options.maxStates

    /** Bytes of the analysis of reachable lengths, and of one table of possible completions. */
    val maxReachabilityBytes: Long = 4 * MIB

    /** Bytes of the counts for the lengths that are in work while strings are counted. */
    val maxCountingBytes: Long = 8 * MIB
    val maxWalkMemoryBytes: Long = 16 * MIB

    val maxWorkSteps: Long = (options.maxStates * 1_024L).coerceIn(1_000_000L, 64_000_000L)

    /** Steps of the optional stages, whose failure only selects another strategy. */
    val ambiguityWorkSteps: Long = (maxWorkSteps / 8).coerceAtMost(2_097_152L)
    val determinizationWorkSteps: Long = (maxWorkSteps / 4).coerceAtMost(4_194_304L)

    /** Steps that the optional stages must leave for the mandatory stages after them. */
    val reservedWorkSteps: Long = maxWorkSteps / 4

    private companion object {
        const val MIB: Long = 1_048_576L

        const val TRANSITIONS_PER_STATE: Long = 16
        const val MAX_TRANSITIONS: Long = 524_288

        /** A string of the longest output has one state per character, and a start and an end. */
        const val STATES_BESIDES_OUTPUT: Int = 2

        fun transitionsFor(states: Int): Long = (states * TRANSITIONS_PER_STATE).coerceAtMost(MAX_TRANSITIONS)
    }
}
