package art.galushko.deregex.internal.automaton

import art.galushko.deregex.internal.charset.OrderingSegment

/**
 * Finds characters by their place in the generation order, in which the ordering segments of an alphabet list them.
 *
 * The position of a character is its number among all characters, so a single `int` stands for a segment and an offset
 * within it.
 */
internal class MintermOrderIndex(mintermCount: Int, segments: List<OrderingSegment>) {
    /** The minterms in the order of their first characters. */
    val canonicalOrder: IntArray = segments.map { segment -> segment.mintermId }.distinct().toIntArray()

    /** The first character of each minterm in generation order. */
    val firstCodePoints: IntArray = IntArray(mintermCount)

    /** The segments of each minterm in ascending order. [groupStarts] has the start of each group. */
    private val groupStarts = IntArray(mintermCount + 1)
    private val groupedSegments = IntArray(segments.size)

    /** Number of characters of the same minterm in the segments up to and including each of [groupedSegments]. */
    private val charactersUpTo = IntArray(segments.size)

    /** Position at which each segment starts, and at the end the number of all characters. */
    private val positions = IntArray(segments.size + 1)

    init {
        segments.forEach { segment -> groupStarts[segment.mintermId + 1]++ }
        for (minterm in 0 until mintermCount) {
            groupStarts[minterm + 1] += groupStarts[minterm]
        }
        val nextSlots = groupStarts.copyOf(mintermCount)
        segments.forEachIndexed { index, segment ->
            val slot = nextSlots[segment.mintermId]++
            val isFirst = slot == groupStarts[segment.mintermId]
            if (isFirst) {
                firstCodePoints[segment.mintermId] = segment.startCodePoint
            }
            groupedSegments[slot] = index
            charactersUpTo[slot] = segment.count + if (isFirst) 0 else charactersUpTo[slot - 1]
            positions[index + 1] = positions[index] + segment.count
        }
    }

    /** Number of characters of [minterm] in the segments before [segment]. */
    fun charactersBefore(segment: Int, minterm: Int): Int {
        val groupStart = groupStarts[minterm]
        val segmentsBefore = countBelow(groupedSegments, segment, groupStart, groupStarts[minterm + 1])
        return if (segmentsBefore == 0) 0 else charactersUpTo[groupStart + segmentsBefore - 1]
    }

    /** Index of the ordering segment with the character at [position], or the number of segments behind the last one. */
    fun segmentAt(position: Int): Int = countBelow(positions, position + 1, from = 0, until = positions.size) - 1

    /** Position of the first character of the ordering segment [index]. The number of segments gives the end. */
    fun segmentStart(index: Int): Int = positions[index]

    /** How many of the [ascending] values in `from until until` are smaller than [limit]. */
    private fun countBelow(ascending: IntArray, limit: Int, from: Int, until: Int): Int {
        var first = from
        var last = until
        while (first < last) {
            val middle = (first + last) ushr 1
            if (ascending[middle] < limit) first = middle + 1 else last = middle
        }
        return first - from
    }
}
