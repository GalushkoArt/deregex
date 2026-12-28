package art.galushko.deregex.internal.normalizer

import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.parser.AstMemory
import art.galushko.deregex.internal.parser.RegexAst
import art.galushko.deregex.internal.parser.fold

/**
 * Removes nodes that group others without changing what they match: a sequence in a sequence, an alternation in an
 * alternation, empty items, and `{1}`.
 *
 * Nothing that could be unsupported gets lost, so [LookaroundValidator] can check the flattened tree instead of having
 * to look through groups.
 */
internal class AstFlattener(private val ctx: CompileContext) {
    /** Returns [root] itself if there is nothing to remove, so that both trees share as much as possible. */
    fun flatten(root: RegexAst): RegexAst = root.fold { node, flatChildren ->
        ctx.workBudget.charge(1L)
        val flat = when (node) {
            RegexAst.Empty, is RegexAst.CharAtom, is RegexAst.Assertion -> node
            is RegexAst.Sequence -> node.withItems(joinSequences(flatChildren))
            is RegexAst.Alternation -> node.withBranches(joinAlternations(flatChildren))
            is RegexAst.Repeat -> flattenRepeat(node, flatChildren.single())
            is RegexAst.Lookaround -> node.withBody(flatChildren.single())
        }
        if (flat !== node) {
            ctx.automatonBudget.reserve(AstMemory.nodeBytes(flat))
        }
        flat
    }

    private fun flattenRepeat(node: RegexAst.Repeat, body: RegexAst): RegexAst =
        if (node.min == 1 && node.max == 1) body else node.with(body, node.min, node.max)
}
