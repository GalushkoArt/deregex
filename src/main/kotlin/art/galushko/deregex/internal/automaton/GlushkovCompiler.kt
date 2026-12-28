package art.galushko.deregex.internal.automaton

import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.charset.CodePointRangeSet
import art.galushko.deregex.internal.collections.IntBuffer
import art.galushko.deregex.internal.parser.RegexAst

/**
 * Compiles patterns without assertions by Glushkov's construction. For every part of the pattern it finds out at which
 * positions a match can start and end, and connects the ends of one part to the starts of the next. The states of the
 * automaton are the positions, so there are no edges without a character that would have to be removed later.
 *
 * Every copy of a repeated part has positions of its own. The copies are nested as in `a(a(a)?)?`, so `a{1,3}` has only
 * one way to read `aa`.
 *
 * The recursion follows the syntax tree, whose depth the parser limits. An instance compiles one pattern.
 */
internal class GlushkovCompiler(
    private val ctx: CompileContext,
    private val alphabet: MintermAlphabet,
    private val useSemantic: Boolean,
) {
    private val positions = PositionGraph(ctx)

    /** Positions with the same characters share one array. */
    private val mintermsOfSets = HashMap<CodePointRangeSet, IntArray>()

    fun compile(body: RegexAst): Automaton {
        val whole = fragmentOf(body)
        return positions.toAutomaton(whole.first, whole.last, whole.nullable)
    }

    /** Inlined to save a stack frame for each nesting level. A deeply nested pattern has to work on a small stack. */
    @Suppress("NOTHING_TO_INLINE")
    private inline fun fragmentOf(node: RegexAst): Fragment {
        ctx.workBudget.charge(1L)
        return when (node) {
            RegexAst.Empty -> Fragment.EMPTY
            is RegexAst.CharAtom -> ofAtom(node)
            is RegexAst.Sequence -> ofSequence(node.items)
            is RegexAst.Alternation -> ofAlternation(node.branches)
            is RegexAst.Repeat -> ofRepeat(node)
            is RegexAst.Assertion, is RegexAst.Lookaround -> error("Glushkov's construction has no assertions")
        }
    }

    private fun ofAtom(node: RegexAst.CharAtom): Fragment {
        val minterms = mintermsOfSets.getOrPut(node.codePoints(useSemantic)) {
            ctx.workBudget.charge(maxOf(1L, alphabet.size.toLong()))
            alphabet.matchingMinterms(node.codePoints(useSemantic))
        }
        if (minterms.isEmpty()) {
            return Fragment.NOTHING
        }
        val position = intArrayOf(positions.addPosition(minterms))
        return Fragment(position, position, nullable = false)
    }

    private fun ofSequence(items: List<RegexAst>): Fragment {
        var whole = Fragment.EMPTY
        for (item in items) {
            val next = fragmentOf(item)
            positions.connect(whole.last, next.first)
            whole = Fragment(
                first = if (whole.nullable) whole.first + next.first else whole.first,
                last = if (next.nullable) whole.last + next.last else next.last,
                nullable = whole.nullable && next.nullable,
            )
            if (whole.matchesNothing) {
                break
            }
        }
        return whole
    }

    private fun ofAlternation(branches: List<RegexAst>): Fragment {
        val first = IntBuffer()
        val last = IntBuffer()
        var nullable = false
        for (branch in branches) {
            val fragment = fragmentOf(branch)
            fragment.first.forEach(first::add)
            fragment.last.forEach(last::add)
            nullable = nullable || fragment.nullable
        }
        return Fragment(first.toArray(), last.toArray(), nullable)
    }

    /** Without an upper bound, the last of the copies that are needed can follow itself. */
    private fun ofRepeat(node: RegexAst.Repeat): Fragment {
        val first = IntBuffer()
        val last = IntBuffer()
        var copy = Fragment.EMPTY
        for (count in 1..(node.max ?: maxOf(1, node.min))) {
            val previous = copy
            copy = fragmentOf(node.body)
            // If the body can be empty, a copy can also follow one further back.
            positions.connect(if (copy.nullable) last.toArray() else previous.last, copy.first)
            if (count == 1 || copy.nullable) {
                copy.first.forEach(first::add)
            }
            if (count >= node.min || copy.nullable) {
                copy.last.forEach(last::add)
            }
            if (copy.matchesNothing || copy.matchesOnlyEmpty) {
                break
            }
        }
        if (node.max == null) {
            positions.connect(copy.last, copy.first)
        }
        return Fragment(first.toArray(), last.toArray(), nullable = node.min == 0 || copy.nullable)
    }

    /**
     * What is known about a part of the pattern: the positions at which a match can start and end, both ascending, and
     * whether it can match the empty string.
     */
    private class Fragment(val first: IntArray, val last: IntArray, val nullable: Boolean) {
        val matchesNothing: Boolean
            get() = last.isEmpty() && !nullable

        val matchesOnlyEmpty: Boolean
            get() = last.isEmpty() && nullable

        companion object {
            val EMPTY: Fragment = Fragment(IntArray(0), IntArray(0), nullable = true)
            val NOTHING: Fragment = Fragment(IntArray(0), IntArray(0), nullable = false)
        }
    }
}
