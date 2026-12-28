package art.galushko.deregex.internal.parser

import art.galushko.deregex.internal.limits.ByteBudget

/**
 * Memory of the syntax tree. It counts against a limit of its own and against [compileBudget], which also pays for the
 * automata that are alive at the same time.
 */
internal class AstMemory(
    pattern: String,
    maxBytes: Long,
    private val compileBudget: ByteBudget,
) {
    private val treeBudget = ByteBudget(pattern, "astMemory", maxBytes)

    fun charge(bytes: Long) {
        treeBudget.reserve(bytes)
        compileBudget.reserve(bytes)
    }

    companion object {
        /** An atom, assertion, repeat, or lookaround with its slot in the list of its parent. */
        const val NODE_BYTES: Long = 40L

        /** A sequence or alternation with its list, apart from the slots that its children pay for. */
        const val LIST_NODE_BYTES: Long = 48L
        private const val SLOT_BYTES: Long = 4L

        /** Bytes of [node] itself, without the nodes below it. */
        fun nodeBytes(node: RegexAst): Long = when (node) {
            RegexAst.Empty -> 0L
            is RegexAst.Sequence -> LIST_NODE_BYTES + node.items.size * SLOT_BYTES
            is RegexAst.Alternation -> LIST_NODE_BYTES + node.branches.size * SLOT_BYTES
            is RegexAst.CharAtom, is RegexAst.Assertion, is RegexAst.Repeat, is RegexAst.Lookaround -> NODE_BYTES
        }
    }
}
