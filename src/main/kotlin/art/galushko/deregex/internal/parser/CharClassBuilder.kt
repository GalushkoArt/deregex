package art.galushko.deregex.internal.parser

import art.galushko.deregex.internal.charset.CaseFolding
import art.galushko.deregex.internal.charset.CodePointRangeSet
import art.galushko.deregex.internal.collections.IntBuffer

/**
 * Collects the members of one character class while [CharClassParser] reads them, and computes the sets of the class.
 *
 * A class is an intersection of one or more operands, and an operand is the union of its items.
 */
internal class CharClassBuilder(private val cursor: ParserCursor) {
    private var operand = Operand()

    /** Intersection of the operands before the current one, if there are any. */
    private var intersection: AtomSets? = null
    private var lastOperator: Int = -1
    private var allowsTrailingOperator: Boolean = true

    /** Whether the class starts with `&&`, which Java ignores. */
    var isLedByIntersection: Boolean = false
        private set

    val hasIntersection: Boolean
        get() = intersection != null || isLedByIntersection

    val isOperandEmpty: Boolean
        get() = operand.isEmpty

    val hasMembers: Boolean
        get() = !operand.isEmpty || intersection != null

    /** Whether nothing of the class was read yet. */
    val isEmpty: Boolean
        get() = operand.isEmpty && !hasIntersection

    /** The last item if it is a single character, which starts a range if a hyphen follows. */
    val pendingLiteral: Int?
        get() = operand.pendingLiteral

    val pendingLiteralIndex: Int
        get() = operand.pendingLiteralIndex

    /** Whether the last item is an escape for a set, such as `\w`. */
    val endsWithEscapedSet: Boolean
        get() = operand.endsWithEscapedSet

    fun addLiteral(codePoint: Int, index: Int) {
        flushPendingLiteral()
        operand.isEmpty = false
        operand.hasOwnItem = true
        operand.endsWithEscapedSet = false
        operand.pendingLiteral = codePoint
        operand.pendingLiteralIndex = index
        if (cursor.isJava && codePoint > BMP_MAX) {
            cursor.javaUsesSupplementarySearch = true
        }
    }

    /** Adds the range from the pending literal to [end]. */
    fun closeRange(end: Int) {
        val start = checkNotNull(operand.pendingLiteral) { "A range starts with a literal" }
        operand.pendingLiteral = null
        operand.otherItemCount++
        val touchesSupplementaryOrSurrogates = end > BMP_MAX ||
            (start <= CodePointRangeSet.SURROGATE_MAX && end >= CodePointRangeSet.SURROGATE_MIN)
        if (cursor.isJava && (touchesSupplementaryOrSurrogates || cursor.activeFlags.ignoresCase)) {
            cursor.javaUsesSupplementarySearch = true
        }
        // A lone surrogate was reported as unsupported already.
        if (!CodePointRangeSet.isSurrogate(start) && !CodePointRangeSet.isSurrogate(end)) {
            operand.ranges.add(start)
            operand.ranges.add(end)
        }
    }

    fun addEscapedSet(sets: AtomSets) {
        addSets(sets)
        operand.hasOwnItem = true
        operand.endsWithEscapedSet = true
    }

    fun addNested(sets: AtomSets) {
        if (operand.isEmpty) {
            operand.startsWithNested = true
        }
        addSets(sets)
        operand.endsWithEscapedSet = false
    }

    /** Stands for an item that is unsupported and has no set. */
    fun addUnknownItem() {
        flushPendingLiteral()
        operand.isEmpty = false
        operand.endsWithEscapedSet = false
    }

    fun markLedByIntersection() {
        isLedByIntersection = true
    }

    /** Ends the current operand at the `&&` at index [operator]. Repeated operators count as one. */
    fun startNextOperand(operator: Int) {
        if (operand.isEmpty) {
            return
        }
        if (hasIntersection && operand.startsWithNested && operand.hasOwnItem) {
            cursor.recordUnsupported(operator, "chained '&&' after nested character class with trailing items")
        }
        intersection = intersectWithPrevious(buildOperand())
        allowsTrailingOperator = operand.allowsTrailingOperator
        lastOperator = operator
        operand = Operand()
    }

    fun build(negated: Boolean): AtomSets {
        val positive = buildPositive()
        if (!negated) {
            return positive
        }
        val semantic = cursor.charSets.complement(positive.semantic)
        return AtomSets(semantic, cursor.charSets.intersectWithUniverse(semantic))
    }

    private fun buildPositive(): AtomSets {
        val previous = intersection
        if (previous == null || !operand.isEmpty) {
            return intersectWithPrevious(buildOperand())
        }
        if (!allowsTrailingOperator) {
            cursor.recordUnsupported(lastOperator, "ambiguous trailing '&&' in character class")
        }
        return previous
    }

    private fun addSets(sets: AtomSets) {
        flushPendingLiteral()
        operand.isEmpty = false
        operand.otherItemCount++
        operand.sets = operand.sets.union(sets, cursor.rangeBudget)
    }

    private fun flushPendingLiteral() {
        val codePoint = operand.pendingLiteral ?: return
        operand.pendingLiteral = null
        operand.literalCount++
        if (CaseFolding.foldsAboveLatin1(codePoint, cursor.options.dialect, cursor.activeFlags)) {
            operand.hasLiteralAboveLatin1 = true
        }
        if (cursor.isJava && CaseFolding.needsCodePointSearch(codePoint, cursor.activeFlags)) {
            cursor.javaUsesSupplementarySearch = true
        }
        if (!CodePointRangeSet.isSurrogate(codePoint)) {
            operand.literals.add(codePoint)
            operand.literals.add(codePoint)
        }
    }

    private fun buildOperand(): AtomSets {
        flushPendingLiteral()
        return AtomSets.ofExplicit(foldLiteralsAndRanges()).union(operand.sets, cursor.rangeBudget)
    }

    /** `java.util.regex` folds the case of a range differently than that of a single character. */
    private fun foldLiteralsAndRanges(): CodePointRangeSet {
        val budget = cursor.rangeBudget
        val dialect = cursor.options.dialect
        val flags = cursor.activeFlags
        val literals = CodePointRangeSet.ofPackedRanges(operand.literals.toArray(), budget)
        val ranges = CodePointRangeSet.ofPackedRanges(operand.ranges.toArray(), budget)
        val foldsUnicode = flags.ignoresCase && flags.hasUnicodeCase
        val foldedRanges = if (cursor.isJava && foldsUnicode) {
            CaseFolding.foldJavaUnicodeRanges(ranges, budget)
        } else {
            CaseFolding.foldRangeSet(ranges, dialect, flags, budget)
        }
        return CaseFolding.foldRangeSet(literals, dialect, flags, budget).union(foldedRanges, budget)
    }

    private fun intersectWithPrevious(sets: AtomSets): AtomSets =
        intersection?.intersect(sets, cursor.ctx.universe, cursor.rangeBudget) ?: sets

    /** The items read since the start of the class or the last `&&`. */
    private class Operand {
        /** Single characters and ranges, both as pairs of the first and last code point. */
        val literals = IntBuffer()
        val ranges = IntBuffer()

        /** Union of escaped sets and nested classes. */
        var sets: AtomSets = AtomSets.EMPTY
        var pendingLiteral: Int? = null
        var pendingLiteralIndex: Int = -1
        var isEmpty: Boolean = true
        var startsWithNested: Boolean = false
        var endsWithEscapedSet: Boolean = false

        /** Whether there is an item besides nested classes. */
        var hasOwnItem: Boolean = false
        var literalCount: Int = 0
        var otherItemCount: Int = 0
        var hasLiteralAboveLatin1: Boolean = false

        /** Whether Java ignores an `&&` without a right operand behind these items. */
        val allowsTrailingOperator: Boolean
            get() = literalCount + otherItemCount <= 1 || (otherItemCount == 0 && !hasLiteralAboveLatin1)
    }

    private companion object {
        private const val BMP_MAX: Int = 0xFFFF
    }
}
