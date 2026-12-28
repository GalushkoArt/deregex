package art.galushko.deregex.internal.normalizer

import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.parser.AstMemory
import art.galushko.deregex.internal.parser.RegexAst
import art.galushko.deregex.internal.parser.fold

/**
 * Brings a tree into a normal form that matches the same strings up to the greatest output length, but leads to a
 * smaller automaton:
 *
 * - An atom without characters makes its sequence match nothing, and is dropped from an alternation.
 * - Branches of an alternation that are single characters become one atom.
 * - `(x?)*` and similar repeats of an optional body become a repeat of what is optional.
 * - The upper bound of a repeat is dropped if the greatest output length is reached first.
 *
 * With [useSemantic] the result reads all of Unicode, otherwise only the characters that may be generated.
 */
internal class AstNormalizer(
    private val ctx: CompileContext,
    private val useSemantic: Boolean,
) {
    private val lengths = MatchLengthAnalysis(useSemantic, ctx.workBudget)
    private val maxOutputLength = ctx.options.maxOutputLength

    /** Lookarounds always read what the pattern matches, even around text that is generated. */
    private val lookaroundNormalizer: AstNormalizer by lazy(LazyThreadSafetyMode.NONE) {
        if (useSemantic) this else AstNormalizer(ctx, useSemantic = true)
    }

    /** Returns [root] itself if it is in normal form already, so that both trees share as much as possible. */
    fun normalize(root: RegexAst): RegexAst = root.fold(::normalizeWithoutChildren) { node, children ->
        val normalized = when (node) {
            RegexAst.Empty, is RegexAst.Assertion -> node
            is RegexAst.CharAtom -> if (matchesNothing(node)) RegexAst.CharAtom.EMPTY_LANGUAGE else node
            is RegexAst.Sequence -> normalizeSequence(node, children)
            is RegexAst.Alternation -> normalizeAlternation(node, children)
            is RegexAst.Repeat -> normalizeRepeat(node, children.single())
            is RegexAst.Lookaround -> error("Handled by normalizeWithoutChildren")
        }
        normalized.also { charge(node, normalized) }
    }

    private fun normalizeWithoutChildren(node: RegexAst): RegexAst? {
        val normalized = when {
            node is RegexAst.Repeat && node.max == 0 -> RegexAst.Empty
            node is RegexAst.Lookaround -> node.withBody(lookaroundNormalizer.normalize(node.body))
            else -> return null
        }
        return normalized.also { charge(node, normalized) }
    }

    private fun charge(node: RegexAst, normalized: RegexAst) {
        ctx.workBudget.charge(1L)
        if (normalized !== node) {
            ctx.automatonBudget.reserve(AstMemory.nodeBytes(normalized))
        }
    }

    /** Whether [node] is an atom without characters. No other node in normal form matches nothing for that reason. */
    fun matchesNothing(node: RegexAst): Boolean = node is RegexAst.CharAtom && node.codePoints(useSemantic).isEmpty

    private fun normalizeSequence(node: RegexAst.Sequence, items: List<RegexAst>): RegexAst =
        if (items.any(::matchesNothing)) RegexAst.CharAtom.EMPTY_LANGUAGE else node.withItems(joinSequences(items))

    private fun normalizeAlternation(node: RegexAst.Alternation, branches: List<RegexAst>): RegexAst {
        val others = ArrayList<RegexAst>(branches.size)
        var atom: RegexAst.CharAtom? = null
        var hasEmpty = false
        for (branch in joinAlternations(branches)) {
            when {
                matchesNothing(branch) -> Unit
                branch is RegexAst.CharAtom -> atom = atom?.let { other -> union(other, branch) } ?: branch
                branch !== RegexAst.Empty -> others.add(branch)
                !hasEmpty -> {
                    hasEmpty = true
                    others.add(branch)
                }
            }
        }
        atom?.let(others::add)
        return if (others.isEmpty()) RegexAst.CharAtom.EMPTY_LANGUAGE else node.withBranches(others)
    }

    private fun union(left: RegexAst.CharAtom, right: RegexAst.CharAtom): RegexAst.CharAtom = RegexAst.CharAtom(
        semantic = left.semantic.union(right.semantic, ctx.rangeBudget),
        emission = left.emission.union(right.emission, ctx.rangeBudget),
        startIndex = left.startIndex,
        isDot = left.isDot || right.isDot,
    )

    private fun normalizeRepeat(node: RegexAst.Repeat, body: RegexAst): RegexAst = when {
        body === RegexAst.Empty -> RegexAst.Empty
        matchesNothing(body) -> if (node.min == 0) RegexAst.Empty else RegexAst.CharAtom.EMPTY_LANGUAGE
        body is RegexAst.Assertion -> if (node.min == 0) RegexAst.Empty else body
        node.min == 1 && node.max == 1 -> body
        lengths.of(body).nullability == Nullability.ALWAYS -> normalizeRepeatOfOptional(node, body)
        else -> boundRepeat(node, body)
    }

    /** Any number of repetitions of a [body] that is optional anyway may be left out, so the minimum is 0. */
    private fun normalizeRepeatOfOptional(node: RegexAst.Repeat, body: RegexAst): RegexAst {
        if (body is RegexAst.Repeat && body.min == 0) {
            val outerMax = node.max?.toLong()
            val innerMax = body.max?.toLong()
            val max = if (outerMax == null || innerMax == null) null else outerMax * innerMax
            return repeatUpTo(node, body.body, max)
        }
        if (body is RegexAst.Alternation) {
            val branches = body.branches.filter { branch -> branch !== RegexAst.Empty }
            return repeatUpTo(node, body.withBranches(branches), node.max?.toLong())
        }
        return repeatUpTo(node, body, node.max?.toLong())
    }

    /** [body] up to [max] times, or without an upper bound if the output is full before [max] is reached. */
    private fun repeatUpTo(node: RegexAst.Repeat, body: RegexAst, max: Long?): RegexAst {
        val unit = lengths.of(body).minNonEmpty
        val maxThatFits = if (unit > 0) maxOutputLength / unit else Int.MAX_VALUE
        return when {
            maxThatFits == 0 -> RegexAst.Empty
            max == null || max > maxThatFits -> node.with(body, 0, null)
            else -> node.with(body, 0, max.toInt())
        }
    }

    private fun boundRepeat(node: RegexAst.Repeat, body: RegexAst): RegexAst {
        val unit = lengths.of(body).min
        if (unit == 0) {
            return node.with(body, node.min, node.max)
        }
        val maxThatFits = maxOutputLength / unit
        return when {
            node.min > maxThatFits -> RegexAst.CharAtom.EMPTY_LANGUAGE
            node.max != null && node.max > maxThatFits -> node.with(body, node.min, null)
            else -> node.with(body, node.min, node.max)
        }
    }
}
