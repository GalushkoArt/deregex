package art.galushko.deregex.internal.compiler

import art.galushko.deregex.UnsupportedRegexFeatureException
import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.normalizer.AstFlattener
import art.galushko.deregex.internal.normalizer.AstNormalizer
import art.galushko.deregex.internal.normalizer.LookaroundValidator
import art.galushko.deregex.internal.normalizer.NormalizedPattern
import art.galushko.deregex.internal.normalizer.PinnedLookarounds
import art.galushko.deregex.internal.parser.RegexParser

/** A pattern that was parsed, found to be supported, and brought into normal form. */
internal class PreparedPattern private constructor(
    val normalized: NormalizedPattern,
    val javaUsesSupplementarySearch: Boolean,
) {
    companion object {
        /** With [useSemantic] the result reads all that the pattern matches, otherwise only what may be generated. */
        fun of(ctx: CompileContext, useSemantic: Boolean): PreparedPattern {
            // The parsed tree is gone when the scope ends. Only the normal form stays charged to the budget.
            val prepared = ctx.automatonBudget.scoped { prepare(ctx, useSemantic) }
            ctx.automatonBudget.reserve(prepared.normalized.retainedBytes())
            return prepared
        }

        private fun prepare(ctx: CompileContext, useSemantic: Boolean): PreparedPattern {
            val parsed = RegexParser.parse(ctx)
            parsed.firstUnsupported?.let { feature ->
                throw UnsupportedRegexFeatureException.create(ctx.pattern, feature.index, feature.name)
            }
            val flat = AstFlattener(ctx).flatten(parsed.ast)
            LookaroundValidator(ctx).validate(flat)
            val normalized = AstNormalizer(ctx, useSemantic).normalize(flat)
            return PreparedPattern(PinnedLookarounds(ctx).extract(normalized), parsed.javaUsesSupplementarySearch)
        }
    }
}
