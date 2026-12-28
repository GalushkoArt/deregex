package art.galushko.deregex.internal.automaton

import art.galushko.deregex.RegexDialect
import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.automaton.AssertionGraph.Fragment
import art.galushko.deregex.internal.charset.CodePointRangeSet
import art.galushko.deregex.internal.collections.StateSet
import art.galushko.deregex.internal.parser.AssertionKind
import art.galushko.deregex.internal.parser.RegexAst

/** The text around a match that only has to be a part of the string. */
internal class SurroundingText(
    val universe: CodePointRangeSet,
    /** Whether the search for a match also tries the position between the two halves of a surrogate pair. */
    val hasMatchesInsidePairs: Boolean,
)

/**
 * Translates a syntax tree into an [AssertionGraph] by Thompson's construction. Every part of the pattern becomes a
 * fragment with one start and one end, and edges without a label connect the fragments. Every copy of a repeated part
 * has a fragment of its own.
 *
 * The recursion follows the syntax tree, whose depth the parser limits.
 */
internal class ThompsonBuilder(
    private val ctx: CompileContext,
    private val graph: AssertionGraph,
    private val useSemantic: Boolean,
) {
    fun build(root: RegexAst): Fragment = fragmentOf(root)

    /** Inlined to save a stack frame for each nesting level. A deeply nested pattern has to work on a small stack. */
    @Suppress("NOTHING_TO_INLINE")
    private inline fun fragmentOf(node: RegexAst): Fragment {
        ctx.workBudget.charge(1L)
        return when (node) {
            RegexAst.Empty -> ofEmpty()
            is RegexAst.CharAtom, is RegexAst.Assertion, is RegexAst.Lookaround -> ofSingleEdge(node)
            is RegexAst.Sequence -> ofSequence(node.items)
            is RegexAst.Alternation -> ofAlternation(node.branches)
            is RegexAst.Repeat -> ofRepeat(node)
        }
    }

    private fun ofEmpty(): Fragment = graph.addNode().let { node -> Fragment(node, node) }

    private fun ofSingleEdge(node: RegexAst): Fragment {
        val fragment = Fragment(graph.addNode(), graph.addNode())
        if (node !is RegexAst.CharAtom || !node.codePoints(useSemantic).isEmpty) {
            graph.addEdge(fragment.start, fragment.end, node)
        }
        return fragment
    }

    private fun ofSequence(items: List<RegexAst>): Fragment {
        if (items.isEmpty()) {
            return ofEmpty()
        }
        val first = fragmentOf(items.first())
        var end = first.end
        for (i in 1 until items.size) {
            val next = fragmentOf(items[i])
            graph.addEdge(end, next.start)
            end = next.end
        }
        return Fragment(first.start, end)
    }

    private fun ofAlternation(branches: List<RegexAst>): Fragment {
        val whole = Fragment(graph.addNode(), graph.addNode())
        for (branch in branches) {
            val fragment = fragmentOf(branch)
            graph.addEdge(whole.start, fragment.start)
            graph.addEdge(fragment.end, whole.end)
        }
        return whole
    }

    private fun ofRepeat(node: RegexAst.Repeat): Fragment {
        val start = graph.addNode()
        var last = start
        repeat(node.min) {
            val copy = fragmentOf(node.body)
            graph.addEdge(last, copy.start)
            last = copy.end
        }
        if (node.max == node.min) {
            return Fragment(start, last)
        }
        val end = graph.addNode()
        graph.addEdge(last, end)
        // Without an upper bound, one optional copy is enough, because it can follow itself.
        repeat(if (node.max == null) 1 else node.max - node.min) {
            val copy = fragmentOf(node.body)
            graph.addEdge(last, copy.start)
            graph.addEdge(copy.end, end)
            last = copy.end
            if (node.max == null) {
                graph.addEdge(copy.end, copy.start)
            }
        }
        return Fragment(start, end)
    }

    /** Puts any [text] before and behind the [match]. */
    fun surround(match: Fragment, text: SurroundingText): Fragment {
        val before = graph.addNode()
        val behind = graph.addNode()
        val character = RegexAst.CharAtom(text.universe, text.universe, startIndex = -1)
        graph.addEdge(before, before, character)
        graph.addEdge(behind, behind, character)
        graph.addEdge(before, match.start)
        graph.addEdge(match.end, behind)
        if (text.hasMatchesInsidePairs && text.universe.hasSupplementary) {
            val (_, pairs) = text.universe.splitBmpAndSupplementary()
            addMatchesInsidePairs(match, Fragment(before, behind), RegexAst.CharAtom(pairs, pairs, startIndex = -1))
        }
        return Fragment(before, behind)
    }

    /**
     * Adds the matches that start between the two halves of a surrogate pair. The first half then belongs to the text
     * before the match. The second half is read by a dot in Java, or it belongs to the text behind an empty match.
     *
     * The graph only reads whole characters, so the way through the match becomes an edge that reads the whole [pair].
     */
    private fun addMatchesInsidePairs(match: Fragment, whole: Fragment, pair: RegexAst.CharAtom) {
        val reached = StateSet(graph.nodeCount, ctx.automatonBudget)
        reached.add(match.start)
        var next = 0
        while (next < reached.size) {
            ctx.workBudget.charge(1L)
            graph.forEachEdge(reached.getAt(next++)) { target, label ->
                when {
                    label is RegexAst.CharAtom -> if (readsHalfPair(label)) graph.addEdge(whole.start, target, pair)
                    holdsInsidePair(label) -> reached.add(target)
                }
            }
        }
        if (match.end in reached) {
            graph.addEdge(whole.start, whole.end, pair)
        }
        reached.release()
    }

    private fun readsHalfPair(atom: RegexAst.CharAtom): Boolean = atom.isDot && ctx.options.dialect == RegexDialect.JAVA

    /** A half of a pair is no word character, no line terminator, and in no character class. */
    private fun holdsInsidePair(label: RegexAst?): Boolean = when (label) {
        is RegexAst.Assertion -> label.kind == AssertionKind.NON_WORD_BOUNDARY
        is RegexAst.Lookaround -> label.positive == (label.lookahead && readsHalfPair(AssertionTester.singleCharOf(label)))
        else -> true
    }
}
