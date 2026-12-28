package art.galushko.deregex.internal.automaton

import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.collections.IntPair
import art.galushko.deregex.internal.limits.ByteBudget

internal enum class Ambiguity {
    /** Every string has at most one path from an initial to an accepting state. */
    UNAMBIGUOUS,

    /** Some string has two paths. */
    AMBIGUOUS,

    /** The search took too long. */
    UNKNOWN,
}

/**
 * Finds out whether an automaton can read a string in two ways. If it cannot, its paths can be counted instead of its
 * strings, and there is no need to make it deterministic.
 *
 * This is the test of Weber and Seidl. It follows two paths at once that read the same characters and are in different
 * states. Such a pair of paths starts at two initial states, or at a state with two edges for one minterm. The
 * automaton is ambiguous if the two paths can meet again or can both end in accepting states. Any such pair counts,
 * because every state lies on a path from an initial to an accepting state.
 */
internal object AmbiguityChecker {
    fun check(ctx: CompileContext, automaton: Automaton): Ambiguity {
        if (automaton.isDeterministic()) {
            return Ambiguity.UNAMBIGUOUS
        }
        return try {
            if (PairSearch(ctx, automaton).findsTwoPaths()) Ambiguity.AMBIGUOUS else Ambiguity.UNAMBIGUOUS
        } catch (expectedLimit: RegexLimitExceededException) {
            Ambiguity.UNKNOWN
        }
    }

    /** Breadth-first search over the pairs of different states that two paths can be in after the same characters. */
    private class PairSearch(ctx: CompileContext, private val automaton: Automaton) {
        private val workBudget = ctx.workBudget.limitedTo(ctx.limits.ambiguityWorkSteps, ctx.limits.reservedWorkSteps)
        private val pairs = DiscoveredStates(
            ctx = ctx,
            limitName = "ambiguityPairs",
            maxStates = ctx.limits.maxAmbiguityPairs,
            byteBudget = ByteBudget(ctx.pattern, "ambiguityMemory", ctx.limits.maxAmbiguityMemoryBytes),
        )

        fun findsTwoPaths(): Boolean {
            if (separateAtStart() || (0 until automaton.numStates).any(::separateAt)) {
                return true
            }
            var next = 0
            while (next < pairs.size) {
                val pair = pairs[next++]
                if (follow(pair.first, pair.second)) {
                    return true
                }
            }
            return false
        }

        /** Like the functions below, it returns `true` as soon as it finds two paths for one string. */
        private fun separateAtStart(): Boolean {
            val states = automaton.initialStates
            return states.indices.any { i -> (i + 1 until states.size).any { j -> addPair(states[i], states[j]) } }
        }

        /** Two paths can separate at [state] if it has several edges for one minterm, which are next to each other. */
        private fun separateAt(state: Int): Boolean {
            workBudget.charge(1L)
            val end = automaton.outOffsets[state + 1]
            for (edge in automaton.outOffsets[state] until end) {
                var other = edge + 1
                while (other < end && automaton.outMinterms[other] == automaton.outMinterms[edge]) {
                    if (addPair(automaton.outTargets[edge], automaton.outTargets[other++])) {
                        return true
                    }
                }
            }
            return false
        }

        /** Adds the pairs that two paths in [first] and [second] can reach with one more character. */
        private fun follow(first: Int, second: Int): Boolean {
            workBudget.charge(automaton.outOffsets[first + 1].toLong() - automaton.outOffsets[first])
            val end = automaton.outOffsets[second + 1]
            var sameMinterm = automaton.outOffsets[second]
            for (edge in automaton.outOffsets[first] until automaton.outOffsets[first + 1]) {
                val minterm = automaton.outMinterms[edge]
                while (sameMinterm < end && automaton.outMinterms[sameMinterm] < minterm) {
                    sameMinterm++
                }
                var other = sameMinterm
                while (other < end && automaton.outMinterms[other] == minterm) {
                    if (addPair(automaton.outTargets[edge], automaton.outTargets[other++])) {
                        return true
                    }
                }
            }
            return false
        }

        private fun addPair(first: Int, second: Int): Boolean {
            if (first == second) {
                return true
            }
            workBudget.charge(1L)
            if (automaton.accepting[first] && automaton.accepting[second]) {
                return true
            }
            pairs.idOf(IntPair(minOf(first, second), maxOf(first, second)))
            return false
        }
    }
}
