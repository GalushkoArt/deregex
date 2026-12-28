package art.galushko.deregex.internal.generation

import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.automaton.Automaton
import art.galushko.deregex.internal.automaton.AutomatonBuilder
import art.galushko.deregex.internal.automaton.ReachableLengths
import art.galushko.deregex.internal.compiler.AutomatonCompiler
import art.galushko.deregex.internal.compiler.CompiledPattern
import art.galushko.deregex.internal.compiler.Language
import art.galushko.deregex.internal.limits.ByteBudget
import art.galushko.deregex.internal.limits.WorkBudget

/**
 * The strings that a pattern does not match, out of all Unicode strings.
 *
 * It uses a deterministic automaton of the pattern, in which a string fails in one of two ways. Either it reaches a
 * character without an edge, and then every continuation fails too. Or it ends in a state that does not accept.
 */
internal class Complement private constructor(
    private val compiled: CompiledPattern,
    private val language: Language,
    /** For each state the length of the shortest string without a path from there, or [Int.MAX_VALUE]. */
    private val distanceToFailure: IntArray,
    /** Accepts the strings that have a path, but one that ends in a state that does not accept. */
    private val rejecting: Automaton,
    /** Lengths of the strings that [rejecting] accepts, as far as they are shorter than any without a path. */
    private val rejectedLengths: ReachableLengths,
    /** Steps that were needed to build this. */
    val workSteps: Long,
) {
    private val alphabet = language.alphabet
    private val maxLength = compiled.options.maxOutputLength

    /** The state for strings without a path comes after the states of the automaton. */
    private val failed = language.automaton.numStates

    fun estimatedBytes(): Long =
        alphabet.estimatedBytes() + language.automaton.estimatedBytes() + rejectedLengths.estimatedBytes() +
            rejecting.estimatedBytes() + distanceToFailure.size * INT_BYTES

    /**
     * Shortest string with a length in [allowed] that does not match, and among those the first in generation order.
     * Lengths in [preferred], which are the lengths of matching strings, come first, and the empty string comes last.
     */
    fun firstString(allowed: IntRange, preferred: IntRange, workBudget: WorkBudget): String? {
        val nonEmpty = maxOf(1, allowed.first)..allowed.last
        val length = shortestLength(maxOf(nonEmpty.first, preferred.first)..preferred.last)
            ?: shortestLength(nonEmpty)
            ?: shortestLength(allowed)
        return length?.let { firstStringOfLength(length, workBudget) }
    }

    /** Shortest length in [range] for which some string does not match. */
    private fun shortestLength(range: IntRange): Int? {
        val within = range.first..minOf(range.last, maxLength)
        if (within.isEmpty()) {
            return null
        }
        if (within.first !in language.matchLengths) {
            return within.first
        }
        val withoutPath = maxOf(within.first, distanceFromStart())
        return listOfNotNull(
            rejectedLengths.firstIn(within.first..minOf(within.last, language.matchLengths.last)),
            withoutPath.takeIf { length -> length in within && length in language.matchLengths },
            (language.matchLengths.last + 1).takeIf { length -> length in within },
        ).minOrNull()
    }

    private fun distanceFromStart(): Int = distanceToFailure[language.automaton.startOr(failed)]

    private fun firstStringOfLength(length: Int, workBudget: WorkBudget): String {
        val rejections by lazy(LazyThreadSafetyMode.NONE) { rejections(length, workBudget) }
        val text = StringBuilder(length)
        // No string of a length that the pattern does not allow matches, whatever the automaton says.
        var state = if (length in language.matchLengths) language.automaton.startOr(failed) else failed
        var rejectingState = rejecting.startOr(Automaton.NO_STATE)
        while (text.length < length) {
            val minterm = alphabet.orderIndex.canonicalOrder.first { minterm ->
                workBudget.charge(1L)
                val remaining = length - text.length - alphabet.widths[minterm]
                distanceToFailure[language.automaton.targetOr(failed, state, minterm)] <= remaining ||
                    rejections.canComplete(rejecting.targetOr(Automaton.NO_STATE, rejectingState, minterm), remaining)
            }
            text.appendCodePoint(alphabet.orderIndex.firstCodePoints[minterm])
            state = language.automaton.targetOr(failed, state, minterm)
            rejectingState = rejecting.targetOr(Automaton.NO_STATE, rejectingState, minterm)
        }
        return text.toString()
    }

    /** Completions of [length] in [rejecting], or `null` if there are none. */
    private fun rejections(length: Int, workBudget: WorkBudget): CompletionTable? {
        val lengths = if (length < distanceFromStart()) {
            rejectedLengths
        } else {
            ReachableLengths.of(rejecting, alphabet, length, tableBudget(compiled), workBudget)
        }
        if (length !in lengths) {
            return null
        }
        return CompletionTable(rejecting, alphabet, lengths, length, countsStrings = false, tableBudget(compiled), workBudget)
    }

    companion object {
        private const val INT_BYTES: Long = 4L

        private fun Automaton.startOr(none: Int): Int = initialStates.firstOrNull() ?: none

        private fun Automaton.targetOr(none: Int, state: Int, minterm: Int): Int {
            val target = if (state == none) Automaton.NO_STATE else targetOf(state, minterm)
            return if (target == Automaton.NO_STATE) none else target
        }

        private fun CompletionTable?.canComplete(state: Int, remaining: Int): Boolean =
            this != null && state != Automaton.NO_STATE && remaining >= 0 && canComplete(state, remaining)

        /**
         * Builds the complement of [compiled]. One budget covers the automaton of [compiled], which stays alive, and
         * everything that is built here.
         */
        fun of(compiled: CompiledPattern, workBudget: WorkBudget): Complement {
            val stepsBefore = workBudget.used
            val ctx = CompileContext(compiled.pattern, compiled.options, compiled.limits, workBudget)
            val byteBudget = ctx.automatonBudget
            // Makes room. The incoming edges are built again when they are needed.
            compiled.language.automaton.dropIncomingEdges()
            byteBudget.reserve(
                compiled.language.automaton.outgoingBytes() +
                    compiled.language.alphabet.estimatedBytes() +
                    compiled.lengths.estimatedBytes(),
            )
            val language = AutomatonCompiler.compileFullUnicodeDfa(ctx)
            val automaton = language.automaton
            byteBudget.reserve(automaton.estimatedBytes())
            val distances = FailureDistances(language, byteBudget, workBudget).compute()
            val rejecting = rejecting(ctx, automaton)
            val distanceFromStart = distances[automaton.startOr(automaton.numStates)]
            val longest = minOf(compiled.options.maxOutputLength, language.matchLengths.last, distanceFromStart - 1)
            return Complement(
                compiled = compiled,
                language = language,
                distanceToFailure = distances,
                rejecting = rejecting,
                rejectedLengths = ReachableLengths.of(rejecting, language.alphabet, longest, tableBudget(compiled), workBudget),
                workSteps = workBudget.used - stepsBefore,
            )
        }

        private fun rejecting(ctx: CompileContext, automaton: Automaton): Automaton {
            val rows = AutomatonBuilder(ctx, stateCapacity = automaton.numStates, edgeCapacity = automaton.edgeCount)
            for (state in 0 until automaton.numStates) {
                rows.startState(accepts = !automaton.accepting[state])
                for (edge in automaton.outOffsets[state] until automaton.outOffsets[state + 1]) {
                    rows.addEdge(automaton.outMinterms[edge], automaton.outTargets[edge])
                }
            }
            return rows.build(automaton.initialStates)
        }

        private fun tableBudget(compiled: CompiledPattern): ByteBudget =
            ByteBudget(compiled.pattern, "reachabilityMemory", compiled.limits.maxReachabilityBytes)
    }
}
