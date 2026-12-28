package art.galushko.deregex.internal.normalizer

import art.galushko.deregex.MatchMode
import art.galushko.deregex.RegexDialect
import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.parser.AssertionKind
import art.galushko.deregex.internal.parser.RegexAst

/**
 * Finds the lookaheads at the start and the lookbehinds at the end of a pattern.
 *
 * The library supports two forms of lookaround. One that reads a single character may stand anywhere. One that reads
 * more has to be pinned to the start or the end of the input, where it turns into a condition on the whole input.
 */
internal class PinnedLookarounds(private val ctx: CompileContext) {
    private val options = ctx.options

    /**
     * Range of the [items] of a pattern between the assertions and pinned lookarounds at its start and those at its end.
     */
    fun findMiddle(items: List<RegexAst>): IntRange {
        val start = countLeading(items)
        var end = items.size
        var isPinned = options.matchMode == MatchMode.FULL
        while (end > start) {
            val item = items[end - 1]
            when {
                item is RegexAst.Assertion && isStrictEnd(item) -> isPinned = true
                item is RegexAst.Lookaround && (readsSingleChar(item.body) || (isPinned && !item.lookahead)) -> Unit
                else -> break
            }
            end--
        }
        return start until end
    }

    private fun countLeading(items: List<RegexAst>): Int {
        var isPinned = options.matchMode == MatchMode.FULL
        for ((index, item) in items.withIndex()) {
            when {
                item is RegexAst.Assertion && item.isInputStart -> isPinned = true
                item is RegexAst.Lookaround && (readsSingleChar(item.body) || (isPinned && item.lookahead)) -> Unit
                else -> return index
            }
        }
        return items.size
    }

    /**
     * Whether nothing can follow [assertion]. In Java `$` and `\Z` also hold before a final line terminator, but not in
     * a full match, which has to include it.
     */
    private fun isStrictEnd(assertion: RegexAst.Assertion): Boolean = assertion.isInputEnd && when (assertion.kind) {
        AssertionKind.INPUT_END -> true
        AssertionKind.DOLLAR -> options.dialect == RegexDialect.ECMA_262 || options.matchMode == MatchMode.FULL
        else -> options.matchMode == MatchMode.FULL
    }

    /** Moves the pinned lookarounds of [root] out of the body. The pattern was validated and normalized before. */
    fun extract(root: RegexAst): NormalizedPattern {
        val items = if (root is RegexAst.Sequence) root.items else listOf(root)
        val middle = findMiddle(items)
        val (pinned, body) = items.withIndex().partition { (index, item) ->
            index !in middle && item is RegexAst.Lookaround && !readsSingleChar(item.body)
        }
        if (pinned.isEmpty()) {
            return NormalizedPattern(root, emptyList())
        }
        val lookarounds = pinned.map { (_, item) -> item as RegexAst.Lookaround }
            .map { item -> PinnedLookaround(item.body, item.positive, item.lookahead) }
        val bodyItems = body.map { (_, item) -> item }
        val known = LookaroundSet(ctx)
        return NormalizedPattern(
            body = if (root is RegexAst.Sequence) root.withItems(bodyItems) else RegexAst.Empty,
            lookarounds = ctx.automatonBudget.scoped { lookarounds.filter(known::add) },
        )
    }

    companion object {
        /** Whether [node] matches exactly one character, no matter how it is written. */
        fun readsSingleChar(node: RegexAst): Boolean = when (node) {
            is RegexAst.CharAtom -> true
            is RegexAst.Alternation -> node.branches.all(::readsSingleChar)
            else -> false
        }
    }
}
