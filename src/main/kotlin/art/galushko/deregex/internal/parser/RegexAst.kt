package art.galushko.deregex.internal.parser

import art.galushko.deregex.internal.charset.CodePointRangeSet
import art.galushko.deregex.internal.charset.RegexFlags

/** Syntax tree of a pattern. It is immutable. */
internal sealed class RegexAst {
    /** Matches the empty string. */
    object Empty : RegexAst()

    /** One character out of a set. */
    class CharAtom(
        /** Every code point that matches. */
        val semantic: CodePointRangeSet,
        /** The code points that may appear in generated strings. They are part of [semantic]. */
        val emission: CodePointRangeSet,
        val startIndex: Int,
        val isDot: Boolean = false,
    ) : RegexAst() {
        /** The code points that matter to an automaton for matching if [useSemantic], or else for generating. */
        fun codePoints(useSemantic: Boolean): CodePointRangeSet = if (useSemantic) semantic else emission

        companion object {
            /** Matches no string at all. */
            val EMPTY_LANGUAGE: CharAtom = CharAtom(CodePointRangeSet.EMPTY, CodePointRangeSet.EMPTY, startIndex = -1)
        }
    }

    class Sequence(val items: List<RegexAst>) : RegexAst()

    class Alternation(val branches: List<RegexAst>) : RegexAst()

    /** [body] from [min] to [max] times. There is no upper bound if [max] is `null`. */
    class Repeat(
        val body: RegexAst,
        val min: Int,
        val max: Int?,
        val startIndex: Int = -1,
    ) : RegexAst()

    /** A zero-width assertion whose meaning depends on the [flags] in effect. */
    class Assertion(
        val kind: AssertionKind,
        val flags: RegexFlags,
        val startIndex: Int,
    ) : RegexAst() {
        /** Whether this holds nowhere but at the start of the input: `\A`, and `^` without `(?m)`. */
        val isInputStart: Boolean
            get() = kind == AssertionKind.INPUT_START || (kind == AssertionKind.CARET && !flags.isMultiline)

        /**
         * Whether this holds nowhere but at the end of the input or before its final line terminator: `\z`, `\Z`, and
         * `$` without `(?m)`.
         */
        val isInputEnd: Boolean
            get() = kind == AssertionKind.INPUT_END ||
                kind == AssertionKind.INPUT_END_OR_FINAL_TERMINATOR ||
                (kind == AssertionKind.DOLLAR && !flags.isMultiline)
    }

    class Lookaround(
        val body: RegexAst,
        val positive: Boolean,
        val lookahead: Boolean,
        val startIndex: Int,
    ) : RegexAst()

    /** The nodes directly below this one, in the order of the pattern. */
    val children: List<RegexAst>
        get() = when (this) {
            Empty, is CharAtom, is Assertion -> emptyList()
            is Sequence -> items
            is Alternation -> branches
            is Repeat -> listOf(body)
            is Lookaround -> listOf(body)
        }
}

/**
 * This node and the nodes below it. A node comes before its children, and those are in the order of the pattern. They are
 * left out unless [enter] accepts the node.
 */
internal fun RegexAst.nodes(enter: (RegexAst) -> Boolean = { true }): Sequence<RegexAst> = sequence {
    val open = ArrayDeque<RegexAst>()
    open.addLast(this@nodes)
    while (open.isNotEmpty()) {
        val node = open.removeLast()
        yield(node)
        if (enter(node)) {
            open.addAll(node.children.asReversed())
        }
    }
}

/**
 * Computes a result for this node from the leaves up. [combine] gets a node and the results of its children in order.
 * A node with a [known] result is not combined, and the nodes below it are left out.
 *
 * The walk does not recurse, so that a deeply nested pattern works on a thread with a small stack.
 */
internal fun <T : Any> RegexAst.fold(known: (RegexAst) -> T? = { null }, combine: (RegexAst, List<T>) -> T): T {
    known(this)?.let { result -> return result }
    val open = arrayListOf(OpenNode<T>(this))
    while (true) {
        val current = open.last()
        val child = current.nextChild()
        if (child != null) {
            when (val result = known(child)) {
                null -> open.add(OpenNode(child))
                else -> current.results.add(result)
            }
        } else {
            val result = combine(current.node, current.results)
            open.removeLast()
            val parent = open.lastOrNull() ?: return result
            parent.results.add(result)
        }
    }
}

/** A node whose first children have [results] already. */
private class OpenNode<T>(val node: RegexAst) {
    private val children = node.children
    val results = ArrayList<T>(children.size)

    fun nextChild(): RegexAst? = children.getOrNull(results.size)
}
