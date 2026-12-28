package art.galushko.deregex.internal.charset

import art.galushko.deregex.internal.collections.IntBuffer
import art.galushko.deregex.internal.limits.RangeBudget
import java.util.BitSet

/**
 * An immutable set of characters, stored as sorted ranges that neither overlap nor touch.
 *
 * A character is a Unicode scalar value here, which is any code point except for the surrogates U+D800 to U+DFFF.
 */
internal class CodePointRangeSet private constructor(
    /** The first and the last code point of each range in turn. */
    private val bounds: IntArray,
) {
    private val hash: Int = bounds.contentHashCode()

    /** Number of characters. */
    val size: Int

    init {
        var count = 0
        for (i in bounds.indices step 2) {
            count += bounds[i + 1] - bounds[i] + 1
        }
        size = count
    }

    val isEmpty: Boolean
        get() = bounds.isEmpty()

    val intervalCount: Int
        get() = bounds.size / 2

    val retainedBytes: Long
        get() = bounds.size.toLong() * Int.SIZE_BYTES

    /** Whether there is a character above U+FFFF, which takes two `char` values in a string. */
    val hasSupplementary: Boolean
        get() = !isEmpty && bounds.last() > BMP_MAX

    fun minCodePoint(): Int {
        check(!isEmpty) { "An empty set has no smallest code point" }
        return bounds[0]
    }

    fun contains(codePoint: Int): Boolean {
        val index = bounds.binarySearch(codePoint)
        // A code point that is not a bound itself is inside a range if an odd number of bounds is below it.
        return index >= 0 || index.inv() % 2 == 1
    }

    fun isSubsetOf(other: CodePointRangeSet, budget: RangeBudget): Boolean {
        if (this == other) {
            return true
        }
        budget.charge(maxOf(1L, intervalCount.toLong()))
        var j = 0
        for (i in bounds.indices step 2) {
            while (j < other.bounds.size && other.bounds[j + 1] < bounds[i]) {
                j += 2
            }
            if (j == other.bounds.size || other.bounds[j] > bounds[i] || other.bounds[j + 1] < bounds[i + 1]) {
                return false
            }
        }
        return true
    }

    fun union(other: CodePointRangeSet, budget: RangeBudget = RangeBudget.UNLIMITED): CodePointRangeSet = when {
        isEmpty -> other.checked(budget)
        other.isEmpty || this === other -> checked(budget)
        else -> merge(other, budget) { isInThis, isInOther -> isInThis || isInOther }
    }

    fun intersect(other: CodePointRangeSet, budget: RangeBudget = RangeBudget.UNLIMITED): CodePointRangeSet = when {
        isEmpty || other.isEmpty -> EMPTY
        this === other || other === ALL_UNICODE_SCALARS -> checked(budget)
        this === ALL_UNICODE_SCALARS -> other.checked(budget)
        else -> merge(other, budget) { isInThis, isInOther -> isInThis && isInOther }
    }

    fun subtract(other: CodePointRangeSet, budget: RangeBudget = RangeBudget.UNLIMITED): CodePointRangeSet = when {
        isEmpty || this === other -> EMPTY
        other.isEmpty -> checked(budget)
        else -> merge(other, budget) { isInThis, isInOther -> isInThis && !isInOther }
    }

    fun complement(budget: RangeBudget = RangeBudget.UNLIMITED): CodePointRangeSet = ALL_UNICODE_SCALARS.subtract(this, budget)

    /** The characters up to U+FFFF, which take one `char` value in a string, and those above, which take two. */
    fun splitBmpAndSupplementary(budget: RangeBudget = RangeBudget.UNLIMITED): Pair<CodePointRangeSet, CodePointRangeSet> {
        if (!hasSupplementary) {
            return this to EMPTY
        }
        if (bounds[0] > BMP_MAX) {
            return EMPTY to this
        }
        budget.charge(intervalCount.toLong())
        val split = (bounds.indices step 2).first { i -> bounds[i + 1] > BMP_MAX }
        val isRangeCut = bounds[split] <= BMP_MAX
        val bmp = bounds.copyOf(if (isRangeCut) split + 2 else split)
        val supplementary = bounds.copyOfRange(split, bounds.size)
        if (isRangeCut) {
            bmp[split + 1] = BMP_MAX
            supplementary[0] = BMP_MAX + 1
        }
        budget.reserve((bmp.size + supplementary.size).toLong() * Int.SIZE_BYTES)
        return CodePointRangeSet(bmp) to CodePointRangeSet(supplementary)
    }

    /** The first and the last code point of each range in turn. This is the array of the set itself, so do not change it. */
    fun toRawIntervals(): IntArray = bounds

    override fun equals(other: Any?): Boolean =
        this === other || (other is CodePointRangeSet && hash == other.hash && bounds.contentEquals(other.bounds))

    override fun hashCode(): Int = hash

    override fun toString(): String = (bounds.indices step 2).joinToString(prefix = "[", postfix = "]") { i ->
        if (bounds[i] == bounds[i + 1]) name(bounds[i]) else "${name(bounds[i])}..${name(bounds[i + 1])}"
    }

    private fun checked(budget: RangeBudget): CodePointRangeSet {
        budget.checkIntervals(intervalCount)
        return this
    }

    /**
     * The characters for which [keeps] is true, given whether they are in this set and in the other. Neither may be empty.
     *
     * The loop visits in ascending order the code points where one of the sets starts or ends a range, because the answer
     * of [keeps] can change only there. Once a set has ended, it goes on only for characters that are in the other alone.
     */
    private inline fun merge(
        other: CodePointRangeSet,
        budget: RangeBudget,
        keeps: (isInThis: Boolean, isInOther: Boolean) -> Boolean,
    ): CodePointRangeSet {
        budget.charge(intervalCount.toLong() + other.intervalCount)
        return ofSorted(
            RangeBuffer.build(budget) { result ->
                var i = 0
                var j = 0
                var start = -1
                while ((i < bounds.size && j < other.bounds.size) || keeps(i < bounds.size, j < other.bounds.size)) {
                    val next = minOf(changeAt(bounds, i), changeAt(other.bounds, j))
                    if (changeAt(bounds, i) == next) i++
                    if (changeAt(other.bounds, j) == next) j++
                    // Behind the start of a range the index is odd.
                    val isKept = keeps(i % 2 == 1, j % 2 == 1)
                    if (isKept && start < 0) {
                        start = next
                    } else if (!isKept && start >= 0) {
                        result.append(start, next - 1)
                        start = -1
                    }
                }
            },
        )
    }

    companion object {
        const val MAX_CODE_POINT: Int = 0x10FFFF
        const val SURROGATE_MIN: Int = 0xD800
        const val SURROGATE_MAX: Int = 0xDFFF
        private const val BMP_MAX: Int = 0xFFFF

        val EMPTY: CodePointRangeSet = CodePointRangeSet(IntArray(0))

        val ALL_UNICODE_SCALARS: CodePointRangeSet = ofRange(0, MAX_CODE_POINT)

        fun isSurrogate(codePoint: Int): Boolean = codePoint in SURROGATE_MIN..SURROGATE_MAX

        fun ofSingle(codePoint: Int): CodePointRangeSet {
            require(codePoint in 0..MAX_CODE_POINT && !isSurrogate(codePoint)) { "Not a character: ${name(codePoint)}" }
            return CodePointRangeSet(intArrayOf(codePoint, codePoint))
        }

        /** The characters from [start] to [end], without the surrogates between them. */
        fun ofRange(start: Int, end: Int): CodePointRangeSet = ofPackedRanges(intArrayOf(start, end))

        fun ofRanges(vararg ranges: CharRange): CodePointRangeSet =
            ofPackedRanges(IntArray(2 * ranges.size) { i -> if (i % 2 == 0) ranges[i / 2].first.code else ranges[i / 2].last.code })

        /**
         * The characters in any of the ranges that [bounds] has the first and the last code point of in turn. The ranges may
         * overlap, come in any order, and contain surrogates, which are left out.
         */
        fun ofPackedRanges(bounds: IntArray, budget: RangeBudget = RangeBudget.UNLIMITED): CodePointRangeSet {
            require(bounds.size % 2 == 0) { "A range without an end in ${bounds.size} bounds" }
            if (bounds.isEmpty()) {
                return EMPTY
            }
            budget.charge(bounds.size / 2L)
            val sorted = sortRanges(bounds)
            return ofSorted(
                RangeBuffer.build(budget) { result ->
                    for (range in sorted) {
                        result.appendOrExtend(start = (range shr Int.SIZE_BITS).toInt(), end = range.toInt())
                    }
                },
            )
        }

        /** The characters of [text]. The message for an unpaired surrogate calls the text [name]. */
        fun ofChars(text: String, name: String = "text"): CodePointRangeSet {
            val members = BitSet()
            var index = 0
            while (index < text.length) {
                val codePoint = text.codePointAt(index)
                require(!isSurrogate(codePoint)) {
                    val half = if (Character.isHighSurrogate(text[index])) "high" else "low"
                    "$name contains an unpaired $half surrogate at index $index"
                }
                members.set(codePoint)
                index += Character.charCount(codePoint)
            }
            val bounds = IntBuffer()
            var start = members.nextSetBit(0)
            while (start >= 0) {
                val end = members.nextClearBit(start)
                bounds.add(start)
                bounds.add(end - 1)
                start = members.nextSetBit(end)
            }
            return ofSorted(bounds.toArray())
        }

        /** The characters that [predicate] accepts. It is called for every character there is. */
        inline fun matching(predicate: (Int) -> Boolean): CodePointRangeSet {
            val bounds = IntBuffer()
            var start = -1
            for (codePoint in 0..MAX_CODE_POINT + 1) {
                val matches = codePoint <= MAX_CODE_POINT && !isSurrogate(codePoint) && predicate(codePoint)
                if (matches && start < 0) {
                    start = codePoint
                } else if (!matches && start >= 0) {
                    bounds.add(start)
                    bounds.add(codePoint - 1)
                    start = -1
                }
            }
            return ofSorted(bounds.toArray())
        }

        /** The first code point of a range for an even [index], the one behind its last code point for an odd one. */
        private fun changeAt(bounds: IntArray, index: Int): Int = if (index < bounds.size) bounds[index] + index % 2 else Int.MAX_VALUE

        private fun ofSorted(bounds: IntArray): CodePointRangeSet = if (bounds.isEmpty()) EMPTY else CodePointRangeSet(bounds)

        /** The parts of the ranges below and above the surrogates, each with its start in the upper half of the number. */
        private fun sortRanges(bounds: IntArray): LongArray {
            val ranges = LongArray(bounds.size)
            var count = 0
            for (i in bounds.indices step 2) {
                val start = bounds[i]
                val end = bounds[i + 1]
                require(start in 0..end && end <= MAX_CODE_POINT) { "Not a range of code points: ${name(start)}..${name(end)}" }
                val endBelow = minOf(end, SURROGATE_MIN - 1)
                if (start <= endBelow) {
                    ranges[count++] = (start.toLong() shl Int.SIZE_BITS) or endBelow.toLong()
                }
                val startAbove = maxOf(start, SURROGATE_MAX + 1)
                if (startAbove <= end) {
                    ranges[count++] = (startAbove.toLong() shl Int.SIZE_BITS) or end.toLong()
                }
            }
            return ranges.copyOf(count).apply { sort() }
        }

        private fun name(codePoint: Int): String = "U+" + codePoint.toString(radix = 16).uppercase().padStart(length = 4, '0')
    }
}
