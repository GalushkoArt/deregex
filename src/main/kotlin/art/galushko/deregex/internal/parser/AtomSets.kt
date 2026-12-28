package art.galushko.deregex.internal.parser

import art.galushko.deregex.internal.charset.CodePointRangeSet
import art.galushko.deregex.internal.limits.RangeBudget

/** The character sets behind a character class, an escape such as `\d`, or a part of either while it is parsed. */
internal class AtomSets(
    /** Every code point that matches. */
    val semantic: CodePointRangeSet,
    /** The code points that may appear in generated strings. */
    val emission: CodePointRangeSet,
    /**
     * The code points that the pattern names itself, like the `é` in `[é\w]`. They may be generated even if the
     * configured character universe does not have them.
     */
    val explicit: CodePointRangeSet = CodePointRangeSet.EMPTY,
    /** The code points of each `\d`, `\w`, and `\p{...}`. They may be generated if [emission] would be empty otherwise. */
    val fallback: CodePointRangeSet = CodePointRangeSet.EMPTY,
) {
    fun union(other: AtomSets, budget: RangeBudget): AtomSets = when {
        this === EMPTY -> other
        other === EMPTY -> this
        else -> AtomSets(
            semantic = semantic.union(other.semantic, budget),
            emission = emission.union(other.emission, budget),
            explicit = explicit.union(other.explicit, budget),
            fallback = fallback.union(other.fallback, budget),
        )
    }

    /** Like everything else, characters that only one side matches are gone, so a later union cannot bring them back. */
    fun intersect(other: AtomSets, universe: CodePointRangeSet, budget: RangeBudget): AtomSets {
        val common = semantic.intersect(other.semantic, budget)
        val commonExplicit = common.intersect(explicit.union(other.explicit, budget), budget)
        val commonFallback = common.intersect(fallback.union(other.fallback, budget), budget)
        val allowed = common.intersect(universe, budget).union(commonExplicit, budget)
        return AtomSets(common, if (allowed.isEmpty) commonFallback else allowed, commonExplicit, commonFallback)
    }

    companion object {
        val EMPTY: AtomSets = AtomSets(CodePointRangeSet.EMPTY, CodePointRangeSet.EMPTY)

        /** Sets of an atom that names all of its characters. */
        fun ofExplicit(set: CodePointRangeSet): AtomSets = AtomSets(semantic = set, emission = set, explicit = set)
    }
}
