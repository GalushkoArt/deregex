package art.galushko.deregex.internal.normalizer

import art.galushko.deregex.internal.parser.RegexAst

/**
 * A sequence of [items], or the simplest node that means the same. Like the other functions here it returns the
 * receiver if nothing changed, because a rebuilt tree has to share memory with the original one.
 */
internal fun RegexAst.Sequence.withItems(items: List<RegexAst>): RegexAst = when {
    items.isEmpty() -> RegexAst.Empty
    items.size == 1 -> items.single()
    hasSameNodes(items, this.items) -> this
    else -> RegexAst.Sequence(items)
}

/** An alternation of [branches], of which there is at least one. */
internal fun RegexAst.Alternation.withBranches(branches: List<RegexAst>): RegexAst = when {
    branches.size == 1 -> branches.single()
    hasSameNodes(branches, this.branches) -> this
    else -> RegexAst.Alternation(branches)
}

internal fun RegexAst.Repeat.with(body: RegexAst, min: Int, max: Int?): RegexAst.Repeat =
    if (body === this.body && min == this.min && max == this.max) this else RegexAst.Repeat(body, min, max, startIndex)

internal fun RegexAst.Lookaround.withBody(body: RegexAst): RegexAst.Lookaround =
    if (body === this.body) this else RegexAst.Lookaround(body, positive, lookahead, startIndex)

/** [items] with the items of each sequence in its place, and without those that match nothing but the empty string. */
internal fun joinSequences(items: List<RegexAst>): List<RegexAst> = items.flatMap { item ->
    when (item) {
        RegexAst.Empty -> emptyList()
        is RegexAst.Sequence -> item.items
        else -> listOf(item)
    }
}

/** [branches] with the branches of each alternation in its place. */
internal fun joinAlternations(branches: List<RegexAst>): List<RegexAst> =
    branches.flatMap { branch -> if (branch is RegexAst.Alternation) branch.branches else listOf(branch) }

private fun hasSameNodes(left: List<RegexAst>, right: List<RegexAst>): Boolean =
    left.size == right.size && left.indices.all { i -> left[i] === right[i] }
