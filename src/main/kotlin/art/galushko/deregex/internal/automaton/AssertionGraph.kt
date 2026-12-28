package art.galushko.deregex.internal.automaton

import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.collections.LinkedEdges
import art.galushko.deregex.internal.parser.RegexAst

/**
 * Automaton in the making whose edges need not read a character. The label of an edge says when it can be taken. A
 * [RegexAst.CharAtom] reads one of its characters. A [RegexAst.Assertion] or [RegexAst.Lookaround] has to hold and reads
 * nothing. An edge without a label can always be taken.
 */
internal class AssertionGraph(private val ctx: CompileContext) {
    private val edges = LinkedEdges(ctx.automatonBudget)
    private val labels = ArrayList<RegexAst?>()

    val nodeCount: Int
        get() = edges.nodeCount

    fun addNode(): Int {
        ctx.checkLimit("nfaStates", nodeCount + 1L, ctx.limits.maxNfaStates.toLong())
        return edges.addNode()
    }

    fun addEdge(from: Int, to: Int, label: RegexAst? = null) {
        ctx.automatonBudget.reserve(LABEL_BYTES)
        labels.add(label)
        edges.addEdge(from, to)
    }

    /** Runs [action] with the target and the label of every edge that leaves [node]. */
    inline fun forEachEdge(node: Int, action: (Int, RegexAst?) -> Unit) {
        edges.forEachEdge(node) { edge -> action(edges.targetOf(edge), labels[edge]) }
    }

    fun release() {
        edges.release()
        ctx.automatonBudget.release(labels.size * LABEL_BYTES)
        labels.clear()
        labels.trimToSize()
    }

    /** A part of the graph that is entered at [start] and left at [end]. */
    class Fragment(val start: Int, val end: Int)

    private companion object {
        /** One reference, twice because the old array of the list is alive while the list grows. */
        const val LABEL_BYTES: Long = 8L
    }
}
