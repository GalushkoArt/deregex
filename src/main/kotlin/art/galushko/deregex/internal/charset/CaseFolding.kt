package art.galushko.deregex.internal.charset

import art.galushko.deregex.RegexDialect
import art.galushko.deregex.internal.collections.IntBuffer
import art.galushko.deregex.internal.limits.RangeBudget

/**
 * Finds out what a character or a class matches if case is ignored. There are three sets of rules:
 *  - `(?i)` in Java affects only the ASCII letters. `a` matches `A`, but `é` does not match `É`.
 *  - `(?iu)` in Java compares the lower case of the upper case of characters. `k` matches `K` and also the Kelvin sign
 *    U+212A, whose lower case is `k`. A range follows a slightly different rule, see [foldJavaUnicodeRanges].
 *  - The `i` flag of ECMA-262 has the same result as `(?iu)`, except that `ß` matches its capital form `ẞ`, and that `i`
 *    matches neither `İ` nor `ı`.
 */
internal object CaseFolding {
    private const val TO_LOWER: Int = 'a' - 'A'
    private const val LATIN_1_MAX: Int = 0xFF
    private const val BMP_MAX: Int = 0xFFFF

    private val ASCII_UPPER: CodePointRangeSet = CodePointRangeSet.ofRanges('A'..'Z')
    private val ASCII_LOWER: CodePointRangeSet = CodePointRangeSet.ofRanges('a'..'z')

    private val JAVA_GROUPS: CaseGroups by lazy { CaseGroups(RegexDialect.JAVA) }
    private val ECMA_GROUPS: CaseGroups by lazy { CaseGroups(RegexDialect.ECMA_262) }

    /** What the literal [codePoint] matches. */
    fun foldSingle(codePoint: Int, dialect: RegexDialect, flags: RegexFlags): CodePointRangeSet {
        val matches = when {
            !flags.ignoresCase -> null
            !foldsOnlyAscii(dialect, flags) -> groupsOf(dialect).matchesOf(codePoint)
            ASCII_UPPER.contains(codePoint) -> intArrayOf(codePoint, codePoint + TO_LOWER)
            ASCII_LOWER.contains(codePoint) -> intArrayOf(codePoint - TO_LOWER, codePoint)
            else -> null
        }
        return if (matches == null) CodePointRangeSet.ofSingle(codePoint) else CodePointRangeSet.ofPackedRanges(asRanges(matches))
    }

    /** What the characters of [base] match, each on its own. */
    fun foldRangeSet(base: CodePointRangeSet, dialect: RegexDialect, flags: RegexFlags, budget: RangeBudget): CodePointRangeSet {
        if (base.isEmpty || !flags.ignoresCase) {
            return base
        }
        val added = if (foldsOnlyAscii(dialect, flags)) {
            budget.charge(base.intervalCount.toLong())
            otherCaseOfAscii(base)
        } else {
            val groups = groupsOf(dialect)
            budget.charge(groups.members.size.toLong())
            matchesOf(base, groups)
        }
        return addTo(base, added, budget)
    }

    /**
     * What the ranges in [ranges] match under `(?iu)`. Java tests whether a character, its upper case, or the lower case
     * of that is in a range. This is not the same as to fold each character of the range: the literal `İ` matches `i`,
     * because the lower case of both is `i`, but the range `[İ-İ]` does not.
     */
    fun foldJavaUnicodeRanges(ranges: CodePointRangeSet, budget: RangeBudget): CodePointRangeSet {
        if (ranges.isEmpty) {
            return ranges
        }
        val candidates = JAVA_GROUPS.casedCharacters
        budget.charge(candidates.size.toLong())
        val added = IntBuffer()
        for (codePoint in candidates) {
            val upper = Character.toUpperCase(codePoint)
            if (ranges.contains(upper) || ranges.contains(Character.toLowerCase(upper))) {
                added.add(codePoint)
                added.add(codePoint)
            }
        }
        return addTo(ranges, added, budget)
    }

    /** Whether the literal [codePoint] matches a character above U+00FF. */
    fun foldsAboveLatin1(codePoint: Int, dialect: RegexDialect, flags: RegexFlags): Boolean =
        codePoint > LATIN_1_MAX || (dialect == RegexDialect.JAVA && foldsUnicode(flags) && hasMatchAboveLatin1(codePoint))

    /**
     * Whether the literal [codePoint] in a character class makes `java.util.regex` search by code points instead of `char`
     * values. That happens above U+FFFF, and if the class cannot tell from a table for U+0000 to U+00FF, or from a
     * comparison with one `char`, what the literal matches.
     */
    fun needsCodePointSearch(codePoint: Int, flags: RegexFlags): Boolean = when {
        codePoint > BMP_MAX || CodePointRangeSet.isSurrogate(codePoint) -> true
        !foldsUnicode(flags) -> false
        codePoint > LATIN_1_MAX -> CaseGroups.hasOtherCase(codePoint)
        else -> hasMatchAboveLatin1(codePoint)
    }

    private fun hasMatchAboveLatin1(codePoint: Int): Boolean =
        JAVA_GROUPS.matchesOf(codePoint)?.any { match -> match > LATIN_1_MAX } == true

    private fun foldsUnicode(flags: RegexFlags): Boolean = flags.ignoresCase && flags.hasUnicodeCase

    private fun foldsOnlyAscii(dialect: RegexDialect, flags: RegexFlags): Boolean =
        dialect == RegexDialect.JAVA && !flags.hasUnicodeCase

    private fun groupsOf(dialect: RegexDialect): CaseGroups = when (dialect) {
        RegexDialect.JAVA -> JAVA_GROUPS
        RegexDialect.ECMA_262 -> ECMA_GROUPS
    }

    private fun otherCaseOfAscii(base: CodePointRangeSet): IntBuffer {
        val ranges = IntBuffer()
        base.intersect(ASCII_UPPER).toRawIntervals().forEach { bound -> ranges.add(bound + TO_LOWER) }
        base.intersect(ASCII_LOWER).toRawIntervals().forEach { bound -> ranges.add(bound - TO_LOWER) }
        return ranges
    }

    private fun matchesOf(base: CodePointRangeSet, groups: CaseGroups): IntBuffer {
        val ranges = IntBuffer()
        for (codePoint in groups.members) {
            val matches = if (base.contains(codePoint)) groups.matchesOf(codePoint) else null
            matches?.let(::asRanges)?.forEach(ranges::add)
        }
        return ranges
    }

    /** Each of the [codePoints] as a range that starts and ends with it. */
    private fun asRanges(codePoints: IntArray): IntArray = IntArray(2 * codePoints.size) { i -> codePoints[i / 2] }

    /** Returns [base] with the ranges that [added] has the first and the last code point of in turn. */
    private fun addTo(base: CodePointRangeSet, added: IntBuffer, budget: RangeBudget): CodePointRangeSet {
        if (added.size == 0) {
            return base
        }
        val addedSet = CodePointRangeSet.ofPackedRanges(added.toArray(), budget)
        return base.union(addedSet, budget).also { budget.release(addedSet.retainedBytes) }
    }
}
