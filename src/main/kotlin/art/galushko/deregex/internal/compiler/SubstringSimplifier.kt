package art.galushko.deregex.internal.compiler

import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.charset.CodePointRangeSet
import art.galushko.deregex.internal.normalizer.withItems
import art.galushko.deregex.internal.parser.RegexAst
import art.galushko.deregex.internal.parser.nodes

/**
 * Shortens a pattern that only has to occur somewhere in a string of characters from [universe]. The text around the
 * match can stand in for whatever is optional at either end of the match. For example, a string contains a match of
 * `a+b*` if and only if it contains `a`.
 *
 * This matters because the automaton for text around a pattern such as `a+` is ambiguous, and that for `a` is smaller.
 */
internal class SubstringSimplifier(
    private val ctx: CompileContext,
    private val universe: CodePointRangeSet,
    private val useSemantic: Boolean,
) {
    fun simplify(pattern: RegexAst): RegexAst {
        var current = pattern
        while (true) {
            val simpler = when (current) {
                is RegexAst.Alternation -> return simplifyAlternation(current)
                is RegexAst.Sequence -> trimEnds(current)
                else -> dropOptional(current)
            }
            if (simpler === current) {
                return current
            }
            current = simpler
        }
    }

    private fun trimEnds(sequence: RegexAst.Sequence): RegexAst {
        val items = ArrayDeque(sequence.items)
        trim(items, removeEnd = { items.removeFirst() }, restoreEnd = { item -> items.addFirst(item) })
        trim(items, removeEnd = { items.removeLast() }, restoreEnd = { item -> items.addLast(item) })
        return sequence.withItems(items)
    }

    /** Removes items from one end until there is one that a match needs. */
    private fun trim(items: List<RegexAst>, removeEnd: () -> RegexAst, restoreEnd: (RegexAst) -> Unit) {
        while (items.isNotEmpty()) {
            ctx.workBudget.charge(1L)
            val needed = dropOptional(removeEnd())
            if (needed !== RegexAst.Empty) {
                restoreEnd(needed)
                return
            }
        }
    }

    /**
     * If one branch matches the empty string, every string of the universe contains a match. Only branches that match
     * other characters still make a difference.
     */
    private fun simplifyAlternation(alternation: RegexAst.Alternation): RegexAst {
        val branches = alternation.branches.map(::simplify)
        if (branches.none { branch -> branch === RegexAst.Empty }) {
            return RegexAst.Alternation(branches)
        }
        val others = branches.filter { branch -> branch !== RegexAst.Empty && !staysInUniverse(branch) }
        return if (others.isEmpty()) RegexAst.Empty else RegexAst.Alternation(listOf(RegexAst.Empty) + others)
    }

    /** Repeats [node] no more often than a match needs, if the text around the match can hold the other repetitions. */
    private fun dropOptional(node: RegexAst): RegexAst {
        val isOptional = node is RegexAst.Repeat && (node.max == null || node.max > node.min) && staysInUniverse(node.body)
        return when {
            !isOptional -> node
            node.min == 0 -> RegexAst.Empty
            node.min == 1 -> node.body
            else -> RegexAst.Repeat(node.body, node.min, node.min)
        }
    }

    /** Whether all characters of [root] are in the universe. There are no assertions in the patterns of this class. */
    private fun staysInUniverse(root: RegexAst): Boolean =
        universe == CodePointRangeSet.ALL_UNICODE_SCALARS ||
            root.nodes().all { node -> node !is RegexAst.CharAtom || node.codePoints(useSemantic).isSubsetOf(universe, ctx.rangeBudget) }
}
