package art.galushko.deregex.internal.automaton

import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.charset.CharOrderTable
import art.galushko.deregex.internal.charset.CodePointRangeSet
import art.galushko.deregex.internal.charset.OrderingSegment

/**
 * The characters that an automaton reads, divided into minterms. A minterm is a set of characters that no part of the
 * pattern can tell apart. An automaton then needs one edge for a minterm instead of one for each character, and one
 * character of a minterm is enough to find out whether a set of the pattern contains all of them.
 *
 * All characters of a minterm take the same number of UTF-16 units.
 */
internal class MintermAlphabet private constructor(
    val minterms: List<CodePointRangeSet>,
    /** The characters in generation order, as runs of neighbors in one minterm. */
    val orderingSegments: List<OrderingSegment>,
) {
    val size: Int = minterms.size

    /** Number of characters in each minterm. */
    val sizes: IntArray = IntArray(size) { minterm -> minterms[minterm].size }
    val firstCodePoints: IntArray = IntArray(size) { minterm -> minterms[minterm].minCodePoint() }

    /** UTF-16 units of the characters in each minterm. */
    val widths: IntArray = IntArray(size) { minterm -> Character.charCount(firstCodePoints[minterm]) }
    val hasSupplementary: Boolean = widths.any { width -> width == 2 }
    val orderIndex: MintermOrderIndex = MintermOrderIndex(size, orderingSegments)

    /** The minterms that make up [predicate], which is one of those that the alphabet was built for. */
    fun matchingMinterms(predicate: CodePointRangeSet): IntArray =
        firstCodePoints.indices.filter { minterm -> predicate.contains(firstCodePoints[minterm]) }.toIntArray()

    fun estimatedBytes(): Long =
        BASE_BYTES +
            size * BYTES_PER_MINTERM +
            minterms.sumOf { minterm -> minterm.retainedBytes } +
            orderingSegments.size * BYTES_PER_SEGMENT

    companion object {
        private const val BASE_BYTES: Long = 128L
        private const val BYTES_PER_MINTERM: Long = 60L

        /** The segment itself and its three entries in the [MintermOrderIndex]. */
        private const val BYTES_PER_SEGMENT: Long = 44L

        val EMPTY: MintermAlphabet = MintermAlphabet(minterms = emptyList(), orderingSegments = emptyList())

        /**
         * Divides [domain] so that each of the [predicates] contains a minterm either completely or not at all. It starts
         * with a single part, or two if there are characters of both widths, and lets one predicate after the other split
         * the parts.
         */
        fun build(ctx: CompileContext, domain: CodePointRangeSet, predicates: Collection<CodePointRangeSet>): MintermAlphabet {
            val (oneUnit, twoUnits) = domain.splitBmpAndSupplementary(ctx.rangeBudget)
            var minterms = listOf(oneUnit, twoUnits).filterNot { part -> part.isEmpty }
            for (predicate in predicates.toSet()) {
                ctx.workBudget.charge(1L)
                if (!predicate.isEmpty && predicate != domain) {
                    minterms = refine(ctx, minterms, domain, predicate)
                }
            }
            return MintermAlphabet(minterms, CharOrderTable.orderingSegments(ctx.options.charOrdering, minterms))
        }

        private fun refine(
            ctx: CompileContext,
            minterms: List<CodePointRangeSet>,
            domain: CodePointRangeSet,
            predicate: CodePointRangeSet,
        ): List<CodePointRangeSet> {
            // The predicate can have many more ranges than the domain, which would slow down every split.
            val inDomain = predicate.intersect(domain, ctx.rangeBudget)
            val refined = if (inDomain.isEmpty || inDomain == domain) minterms else split(ctx, minterms, inDomain)
            if (inDomain !== predicate && inDomain !== domain) {
                ctx.rangeBudget.release(inDomain.retainedBytes)
            }
            return refined
        }

        /** Splits every minterm of which [predicate] contains only a part. */
        private fun split(ctx: CompileContext, minterms: List<CodePointRangeSet>, predicate: CodePointRangeSet): List<CodePointRangeSet> {
            val parts = ArrayList<CodePointRangeSet>(minterms.size + 1)
            var count = minterms.size
            for (minterm in minterms) {
                ctx.workBudget.charge(1L)
                val inside = minterm.intersect(predicate, ctx.rangeBudget)
                if (inside.isEmpty || inside.size == minterm.size) {
                    if (inside !== minterm && inside !== predicate) {
                        ctx.rangeBudget.release(inside.retainedBytes)
                    }
                    parts.add(minterm)
                } else {
                    count++
                    ctx.checkLimit("minterms", count.toLong(), ctx.limits.maxMinterms.toLong())
                    parts.add(inside)
                    parts.add(minterm.subtract(inside, ctx.rangeBudget))
                }
            }
            return parts
        }
    }
}
