package art.galushko.deregex.internal.charset

import art.galushko.deregex.CharOrdering

/** Puts the characters of an alphabet in the order in which they are tried when strings are generated. */
internal object CharOrderTable {
    private val SUPPLEMENTARY: IntRange = Character.MIN_SUPPLEMENTARY_CODE_POINT..Character.MAX_CODE_POINT

    /**
     * The order of [CharOrdering.READABLE]: all characters of a range come before those of the ranges behind it. A range
     * has only characters that take the same number of `char` values.
     */
    private val READABLE: List<IntRange> = listOf(
        range('a', 'z'),
        range('A', 'Z'),
        range('0', '9'),
        // ASCII punctuation.
        range('!', '/'),
        range(':', '@'),
        range('[', '`'),
        range('{', '~'),
        range(' '),
        // Latin-1 from à to ÿ, then ß, then from À to Þ, then punctuation and symbols.
        range('\u00E0', '\u00F6'),
        range('\u00F8', '\u00FF'),
        range('\u00DF'),
        range('\u00C0', '\u00D6'),
        range('\u00D8', '\u00DE'),
        range('\u00A1', '\u00BF'),
        range('\u00D7'),
        range('\u00F7'),
        // Everything above Latin-1, except for the line separators.
        range('\u0100', '\u2027'),
        range('\u202A', '\uFFFF'),
        SUPPLEMENTARY,
        // Line breaks and spaces.
        range('\n'),
        range('\r'),
        range('\t'),
        range('\u000C'),
        range('\u000B'),
        range('\u00A0'),
        range('\u2028'),
        range('\u2029'),
        range('\u0085'),
        // Control characters.
        range('\u0000', '\u0008'),
        range('\u000E', '\u001F'),
        range('\u007F', '\u0084'),
        range('\u0086', '\u009F'),
    )

    /** The order of [CharOrdering.CODE_POINT]. */
    private val BY_CODE_POINT: List<IntRange> = listOf(range('\u0000', '\uFFFF'), SUPPLEMENTARY)

    /**
     * Cuts the ranges of all [minterms] into segments, in the given [ordering]. The minterms may not overlap. Their
     * index in the list is the [OrderingSegment.mintermId].
     */
    fun orderingSegments(ordering: CharOrdering, minterms: List<CodePointRangeSet>): List<OrderingSegment> {
        val tiers = when (ordering) {
            CharOrdering.READABLE -> READABLE
            CharOrdering.CODE_POINT -> BY_CODE_POINT
        }
        return tiers.flatMap { tier -> segmentsWithin(tier, minterms) }
    }

    private fun segmentsWithin(tier: IntRange, minterms: List<CodePointRangeSet>): List<OrderingSegment> {
        val segments = ArrayList<OrderingSegment>()
        val width = Character.charCount(tier.first)
        for ((id, minterm) in minterms.withIndex()) {
            val bounds = minterm.toRawIntervals()
            for (i in bounds.indices step 2) {
                val start = maxOf(bounds[i], tier.first)
                val end = minOf(bounds[i + 1], tier.last)
                if (start <= end) {
                    segments.add(OrderingSegment(id, start, end - start + 1, width))
                }
            }
        }
        segments.sortBy { segment -> segment.startCodePoint }
        return segments
    }

    private fun range(first: Char, last: Char = first): IntRange = first.code..last.code
}
