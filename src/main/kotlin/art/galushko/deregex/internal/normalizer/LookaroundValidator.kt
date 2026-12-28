package art.galushko.deregex.internal.normalizer

import art.galushko.deregex.RegexDialect
import art.galushko.deregex.UnsupportedRegexFeatureException
import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.parser.RegexAst
import art.galushko.deregex.internal.parser.fold
import art.galushko.deregex.internal.parser.nodes

/**
 * Rejects lookarounds that the library does not support, and constructs that `java.util.regex` treats in ways that the
 * library does not reproduce.
 *
 * It runs before normalization removes anything. Otherwise it would depend on the options whether a pattern with an
 * unsupported part that can never match is accepted.
 */
internal class LookaroundValidator(private val ctx: CompileContext) {
    private val isJava = ctx.options.dialect == RegexDialect.JAVA
    private val lengths = MatchLengthAnalysis(useSemantic = true, ctx.workBudget)

    /** Checks the whole pattern, which was flattened before. */
    fun validate(root: RegexAst) {
        val items = if (root is RegexAst.Sequence) root.items else listOf(root)
        val middle = PinnedLookarounds(ctx).findMiddle(items)
        for ((index, item) in items.withIndex()) {
            if (index !in middle && item is RegexAst.Lookaround) {
                validateLookaround(item)
            } else {
                validateOutsideLookaround(item)
            }
        }
    }

    private fun validateOutsideLookaround(root: RegexAst) {
        for (node in root.nodes { node -> node !is RegexAst.Lookaround }) {
            ctx.workBudget.charge(1L)
            when (node) {
                is RegexAst.Lookaround -> {
                    if (!PinnedLookarounds.readsSingleChar(node.body)) {
                        val place = if (node.lookahead) "lookahead that is not at the start" else "lookbehind that is not at the end"
                        unsupported(node.startIndex, "$place of the input")
                    }
                    validateLookaround(node)
                }
                is RegexAst.Repeat -> validateRepeat(node)
                else -> Unit
            }
        }
    }

    private fun validateLookaround(lookaround: RegexAst.Lookaround) {
        if (isJava && !lookaround.lookahead) {
            validateJavaLookbehind(lookaround)
        }
        for (node in lookaround.body.nodes()) {
            ctx.workBudget.charge(1L)
            when (node) {
                is RegexAst.Lookaround -> unsupported(node.startIndex, "nested lookaround")
                is RegexAst.Repeat -> validateRepeat(node)
                else -> Unit
            }
        }
    }

    /** `java.util.regex` leaves a loop after an iteration that read nothing, also if the next one could read something. */
    private fun validateRepeat(repeat: RegexAst.Repeat) {
        val isLoop = repeat.max == null || repeat.max > 1
        if (isJava && isLoop && lengths.of(repeat.body).nullability == Nullability.CONDITIONALLY) {
            unsupported(repeat.startIndex, "Java zero-width conditional repetition")
        }
    }

    /**
     * Computes the greatest length of a match. Java rejects lookbehinds without an upper bound on it, and counts
     * characters above U+FFFF in ways that depend on the pattern.
     */
    private fun validateJavaLookbehind(lookbehind: RegexAst.Lookaround) {
        fun lengthWithoutChildren(node: RegexAst): Long? = when {
            node is RegexAst.Lookaround -> 0L
            node is RegexAst.Repeat && node.max == null -> unsupported(lookbehind.startIndex, "Java unbounded lookbehind")
            else -> null
        }

        lookbehind.body.fold(::lengthWithoutChildren) { node, childLengths ->
            ctx.workBudget.charge(1L)
            if (node is RegexAst.CharAtom && node.semantic.hasSupplementary) {
                unsupported(lookbehind.startIndex, "Java lookbehind matching supplementary code points")
            }
            val maxLength = when (node) {
                is RegexAst.CharAtom -> 1L
                is RegexAst.Repeat -> childLengths.single() * checkNotNull(node.max)
                is RegexAst.Sequence -> childLengths.sum()
                is RegexAst.Alternation -> childLengths.max()
                RegexAst.Empty, is RegexAst.Assertion, is RegexAst.Lookaround -> 0L
            }
            if (maxLength > Int.MAX_VALUE) {
                unsupported(lookbehind.startIndex, "Java unbounded lookbehind")
            }
            maxLength
        }
    }

    private fun unsupported(index: Int, feature: String): Nothing =
        throw UnsupportedRegexFeatureException.create(ctx.pattern, index, feature)
}
