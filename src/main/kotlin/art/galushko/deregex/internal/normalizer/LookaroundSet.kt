package art.galushko.deregex.internal.normalizer

import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.charset.CodePointRangeSet
import art.galushko.deregex.internal.parser.RegexAst
import art.galushko.deregex.internal.parser.nodes

/**
 * Tells apart lookarounds by their structure, because a condition that is stated twice needs only one automaton. The
 * work of comparing them is charged to the budget of the pattern.
 */
internal class LookaroundSet(private val ctx: CompileContext) {
    private val known = HashMap<Int, MutableList<PinnedLookaround>>()

    /** Returns whether there was no equal lookaround yet. */
    fun add(lookaround: PinnedLookaround): Boolean {
        val sameHash = known.getOrPut(hash(lookaround.body)) { ArrayList() }
        val isNew = sameHash.none { other -> isSame(lookaround, other) }
        if (isNew) {
            ctx.automatonBudget.reserve(ENTRY_BYTES)
            sameHash.add(lookaround)
        }
        return isNew
    }

    private fun isSame(left: PinnedLookaround, right: PinnedLookaround): Boolean =
        left.positive == right.positive && left.lookahead == right.lookahead && isSame(left.body, right.body)

    private fun hash(body: RegexAst): Int = body.nodes().fold(0) { hash, node ->
        ctx.workBudget.charge(1L)
        val own = when (node) {
            is RegexAst.CharAtom -> node.semantic.hashCode()
            is RegexAst.Assertion -> node.kind.ordinal * HASH_FACTOR + node.flags.hashCode()
            is RegexAst.Repeat -> node.min * HASH_FACTOR + (node.max ?: -1)
            is RegexAst.Alternation -> 1
            else -> 0
        }
        hash * HASH_FACTOR + own
    }

    /** Two trees are the same if the same nodes with the same numbers of children come one after the other. */
    private fun isSame(left: RegexAst, right: RegexAst): Boolean = left.nodes().zip(right.nodes()).all { (leftNode, rightNode) ->
        ctx.workBudget.charge(1L)
        isSameNode(leftNode, rightNode) && leftNode.children.size == rightNode.children.size
    }

    private fun isSameNode(left: RegexAst, right: RegexAst): Boolean = when (left) {
        RegexAst.Empty -> right === left
        is RegexAst.CharAtom -> right is RegexAst.CharAtom && isSame(left.semantic, right.semantic)
        is RegexAst.Assertion -> right is RegexAst.Assertion && left.kind == right.kind && left.flags == right.flags
        is RegexAst.Repeat -> right is RegexAst.Repeat && left.min == right.min && left.max == right.max
        is RegexAst.Sequence -> right is RegexAst.Sequence
        is RegexAst.Alternation -> right is RegexAst.Alternation
        is RegexAst.Lookaround -> error("A lookaround holds no other lookaround")
    }

    private fun isSame(left: CodePointRangeSet, right: CodePointRangeSet): Boolean {
        if (left === right) {
            return true
        }
        ctx.workBudget.charge(left.intervalCount.toLong())
        return left == right
    }

    private companion object {
        private const val HASH_FACTOR: Int = 31

        /** A list with its entry in the hash table and the slots of both. */
        private const val ENTRY_BYTES: Long = 80L
    }
}
