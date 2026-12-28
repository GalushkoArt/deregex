package art.galushko.deregex.internal.normalizer

import art.galushko.deregex.internal.limits.WorkBudget
import art.galushko.deregex.internal.parser.RegexAst
import art.galushko.deregex.internal.parser.fold
import java.util.IdentityHashMap

/**
 * Whether a node matches the empty string. A sequence has the lowest value of its items, an alternation the highest of
 * its branches.
 */
internal enum class Nullability {
    NEVER,

    /** Only where an assertion or a lookaround holds. */
    CONDITIONALLY,
    ALWAYS,
}

/** Lengths are in `char` values. They ignore conditions such as assertions, so they are lower bounds. */
internal class MatchLengths(
    val nullability: Nullability,
    /** Length of the shortest match. */
    val min: Int,
    /** Length of the shortest match that is not empty, or 0 if there is none. */
    val minNonEmpty: Int,
)

/**
 * Computes [MatchLengths] from the leaves up. Results are kept, so that asking for each of many nested repeats takes
 * linear time in total. With [useSemantic] an atom counts with everything it matches, otherwise with what is generated.
 */
internal class MatchLengthAnalysis(
    private val useSemantic: Boolean,
    private val workBudget: WorkBudget,
) {
    private val known = IdentityHashMap<RegexAst, MatchLengths>()

    fun of(node: RegexAst): MatchLengths = node.fold(::lookUp) { part, children ->
        workBudget.charge(1L)
        compute(part, children).also { lengths -> known[part] = lengths }
    }

    /** Lengths that are known, or that need no other nodes. */
    private fun lookUp(node: RegexAst): MatchLengths? = when (node) {
        RegexAst.Empty -> EMPTY
        is RegexAst.Assertion, is RegexAst.Lookaround -> ZERO_WIDTH
        is RegexAst.CharAtom -> ofAtom(node)
        is RegexAst.Sequence, is RegexAst.Alternation, is RegexAst.Repeat -> known[node]
    }

    private fun compute(node: RegexAst, children: List<MatchLengths>): MatchLengths = when (node) {
        is RegexAst.Sequence -> ofSequence(children)
        is RegexAst.Alternation -> ofAlternation(children)
        is RegexAst.Repeat -> ofRepeat(node, children.single())
        else -> error("Leaves are looked up: $node")
    }

    private fun ofAtom(atom: RegexAst.CharAtom): MatchLengths {
        val set = atom.codePoints(useSemantic)
        val width = if (set.isEmpty) 0 else Character.charCount(set.minCodePoint())
        return MatchLengths(Nullability.NEVER, width, width)
    }

    private fun ofSequence(items: List<MatchLengths>): MatchLengths {
        val min = saturate(items.sumOf { item -> item.min.toLong() })
        return MatchLengths(
            nullability = items.minOf { item -> item.nullability },
            min = min,
            minNonEmpty = if (min > 0) min else minNonEmptyOf(items),
        )
    }

    private fun ofAlternation(branches: List<MatchLengths>): MatchLengths = MatchLengths(
        nullability = branches.maxOf { branch -> branch.nullability },
        min = branches.minOf { branch -> branch.min },
        minNonEmpty = minNonEmptyOf(branches),
    )

    private fun ofRepeat(node: RegexAst.Repeat, body: MatchLengths): MatchLengths = MatchLengths(
        nullability = if (node.min == 0) Nullability.ALWAYS else body.nullability,
        min = saturate(node.min.toLong() * body.min),
        minNonEmpty = body.minNonEmpty,
    )

    private fun minNonEmptyOf(parts: List<MatchLengths>): Int =
        parts.filter { part -> part.minNonEmpty > 0 }.minOfOrNull { part -> part.minNonEmpty } ?: 0

    private fun saturate(length: Long): Int = length.coerceAtMost(MAX_LENGTH).toInt()

    private companion object {
        /** Longer than any output, and small enough for the sum of the lengths of many items not to overflow. */
        private const val MAX_LENGTH: Long = Int.MAX_VALUE / 2L
        private val EMPTY = MatchLengths(Nullability.ALWAYS, min = 0, minNonEmpty = 0)
        private val ZERO_WIDTH = MatchLengths(Nullability.CONDITIONALLY, min = 0, minNonEmpty = 0)
    }
}
