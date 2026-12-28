package art.galushko.deregex.internal.automaton

import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.charset.CodePointRangeSet
import art.galushko.deregex.internal.collections.IntPair
import art.galushko.deregex.internal.normalizer.PinnedLookaround
import art.galushko.deregex.internal.parser.RegexAst
import java.util.BitSet

/** The strings that [automaton] accepts and whose length is in [matchLengths]. */
internal class LengthBoundAutomaton(val automaton: Automaton, val matchLengths: IntRange)

/**
 * Restricts an automaton to the inputs that meet the lookarounds at the start and the end of a pattern.
 *
 * Every lookaround gets a deterministic automaton of its own. The product construction then runs it side by side with
 * the automaton of the pattern: a state of the product is a pair of states that both are in after the same input.
 * A [LengthLookahead] is cheaper. It only narrows the lengths and the characters.
 */
internal class LookaroundProduct(
    private val ctx: CompileContext,
    /** All characters that an input can have. */
    private val domain: CodePointRangeSet,
    private val alphabet: MintermAlphabet,
) {
    /**
     * Applies the [lookarounds] to the automaton that [compileBody] returns. The automaton is not a parameter, because a
     * parameter would keep it in memory after the first lookaround has replaced it.
     */
    fun intersectAll(lookarounds: List<PinnedLookaround>, compileBody: () -> Automaton): LengthBoundAutomaton {
        var body = Body(compileBody())
        var lengths = 0..ctx.options.maxOutputLength
        for (lookaround in lookarounds) {
            if (body.automaton.isEmpty || lengths.isEmpty()) {
                break
            }
            val ofLength = LengthLookahead.of(lookaround, ctx.options.dialect)
            if (ofLength != null && body.isMeasuredBy(ofLength)) {
                if (!body.readsOnly(ofLength.characters::contains)) {
                    body = body.replacedBy { automaton -> keepEdges(automaton, ofLength.characters) }
                }
                lengths = maxOf(lengths.first, ofLength.count.first)..minOf(lengths.last, ofLength.count.last)
            } else {
                body = body.replacedBy { automaton -> intersect(automaton, lookaround) }
            }
        }
        return LengthBoundAutomaton(if (lengths.isEmpty()) Automaton.EMPTY else body.automaton, lengths)
    }

    private fun keepEdges(automaton: Automaton, characters: CodePointRangeSet): Automaton {
        val isKept = BooleanArray(alphabet.size) { minterm -> characters.contains(alphabet.firstCodePoints[minterm]) }
        val builder = AutomatonBuilder(ctx)
        for (state in 0 until automaton.numStates) {
            ctx.workBudget.charge(1L)
            builder.startState(automaton.accepting[state])
            for (edge in automaton.outOffsets[state] until automaton.outOffsets[state + 1]) {
                if (isKept[automaton.outMinterms[edge]]) {
                    builder.addEdge(automaton.outMinterms[edge], automaton.outTargets[edge])
                }
            }
        }
        return builder.build(automaton.initialStates)
    }

    private fun intersect(automaton: Automaton, lookaround: PinnedLookaround): Automaton {
        val condition = compile(lookaround)
        ctx.automatonBudget.reserve(condition.outgoingBytes())
        return if (lookaround.positive && condition.isEmpty) {
            Automaton.EMPTY
        } else {
            ProductSearch(automaton, condition, lookaround.positive).run()
        }
    }

    /** Deterministic automaton of the inputs that start with a match of the lookahead or end with one of the lookbehind. */
    private fun compile(lookaround: PinnedLookaround): Automaton {
        val anything = RegexAst.Repeat(RegexAst.CharAtom(domain, domain, startIndex = -1), min = 0, max = null)
        val input = RegexAst.Sequence(
            if (lookaround.lookahead) listOf(lookaround.body, anything) else listOf(anything, lookaround.body),
        )
        val needs = AssertionNeeds.of(input, ctx.options.dialect)
        val automaton = if (needs.hasAssertions) {
            AssertionCompiler(ctx, alphabet, needs, useSemantic = true).compile(input, text = null)
        } else {
            GlushkovCompiler(ctx, alphabet, useSemantic = true).compile(input)
        }
        return SubsetDeterminizer.determinize(ctx, automaton)
    }

    /**
     * Breadth-first search over the pairs of states. An input fails the [condition] as soon as there is no edge for it.
     * For a negative lookaround this is a success, so the pair goes on with [failed] as its second state.
     */
    private inner class ProductSearch(
        private val automaton: Automaton,
        private val condition: Automaton,
        private val positive: Boolean,
    ) {
        private val failed = condition.numStates
        private val pairs = DiscoveredStates(ctx, "productStates", ctx.limits.maxProductStates)
        private val builder = AutomatonBuilder(ctx)

        fun run(): Automaton {
            val start = condition.initialStates.firstOrNull() ?: failed
            val initialStates = automaton.initialStates.map { state -> pairs.idOf(IntPair(state, start)) }
            var next = 0
            while (next < pairs.size) {
                addState(pairs[next++])
            }
            pairs.release()
            return builder.build(initialStates.toIntArray())
        }

        private fun addState(pair: IntPair) {
            ctx.workBudget.charge(1L)
            val meetsCondition = pair.second != failed && condition.accepting[pair.second]
            builder.startState(accepts = automaton.accepting[pair.first] && meetsCondition == positive)
            for (edge in automaton.outOffsets[pair.first] until automaton.outOffsets[pair.first + 1]) {
                ctx.workBudget.charge(1L)
                val minterm = automaton.outMinterms[edge]
                val target = if (pair.second == failed) Automaton.NO_STATE else condition.targetOf(pair.second, minterm)
                if (target != Automaton.NO_STATE) {
                    builder.addEdge(minterm, pairs.idOf(IntPair(automaton.outTargets[edge], target)))
                } else if (!positive) {
                    builder.addEdge(minterm, pairs.idOf(IntPair(automaton.outTargets[edge], failed)))
                }
            }
        }
    }

    /** The automaton of the pattern with the lookarounds so far. */
    private inner class Body(val automaton: Automaton) {
        /** Kept because a pattern can have many lookaheads that only ask for a length. */
        private val usedMinterms: BitSet by lazy(LazyThreadSafetyMode.NONE) {
            ctx.workBudget.charge(automaton.edgeCount.toLong())
            BitSet(alphabet.size).also { used -> automaton.outMinterms.forEach(used::set) }
        }

        /** Whether [lookahead] counts every character of the input, and counts it as one unit. */
        fun isMeasuredBy(lookahead: LengthLookahead): Boolean = readsOnly { codePoint ->
            Character.charCount(codePoint) == 1 && !lookahead.finalTerminators.contains(codePoint)
        }

        /** Whether [predicate] holds for all characters that the automaton reads. It must not split a minterm. */
        fun readsOnly(predicate: (Int) -> Boolean): Boolean {
            ctx.workBudget.charge(alphabet.size.toLong())
            return usedMinterms.stream().allMatch { minterm -> predicate(alphabet.firstCodePoints[minterm]) }
        }

        /**
         * Result of [transform], which is charged for [automaton] too, because both are in memory while it runs. What
         * [transform] reserves for other automata is released here. This function is not inline, so that no variable of
         * the caller can still refer to them afterwards.
         */
        fun replacedBy(transform: (Automaton) -> Automaton): Body = ctx.automatonBudget.scoped {
            ctx.automatonBudget.reserve(automaton.outgoingBytes())
            Body(transform(automaton))
        }
    }
}
