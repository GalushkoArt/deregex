package art.galushko.deregex.internal.generation

import art.galushko.deregex.internal.automaton.MintermAlphabet
import art.galushko.deregex.internal.limits.WorkBudget
import art.galushko.deregex.internal.limits.saturatingPlus
import art.galushko.deregex.internal.limits.saturatingTimes

/**
 * The characters of [minterms] in generation order. Each of them takes up as many places as the weight of its minterm says,
 * so a random place favors characters in proportion to their weights.
 *
 * The weights are halved until all places fit into a `Long`. None of them falls below 1.
 */
internal class WeightedCharacters(
    private val alphabet: MintermAlphabet,
    private val minterms: IntArray,
    private val workBudget: WorkBudget,
    weightOf: (Int) -> ULong,
) {
    /** The weight of each of [minterms]. */
    private val weights: LongArray

    /** Number of places. */
    val places: Long

    init {
        // The bits of unsigned numbers, because Kotlin has no stable array for them.
        val scaled = LongArray(minterms.size) { i -> weightOf(i).toLong() }
        var sum = placesOf(scaled)
        while (sum > Long.MAX_VALUE.toULong()) {
            for (i in scaled.indices) {
                scaled[i] = maxOf(1L, scaled[i] ushr 1)
            }
            sum = placesOf(scaled)
        }
        weights = scaled
        places = sum.toLong()
    }

    /** The character that takes up [place]. */
    fun at(place: Long): Choice {
        var first = 0
        var last = alphabet.orderingSegments.size - 1
        while (first < last) {
            val middle = (first + last + 1) ushr 1
            if (placesBefore(middle) <= place) first = middle else last = middle - 1
        }
        val segment = alphabet.orderingSegments[first]
        val index = minterms.indexOf(segment.mintermId)
        return Choice(index, segment.startCodePoint + ((place - placesBefore(first)) / weights[index]).toInt())
    }

    private fun placesBefore(segment: Int): Long {
        workBudget.charge(minterms.size.toLong())
        var sum = 0L
        for (i in minterms.indices) {
            sum += alphabet.orderIndex.charactersBefore(segment, minterms[i]) * weights[i]
        }
        return sum
    }

    private fun placesOf(weights: LongArray): ULong {
        var sum = 0UL
        for (i in minterms.indices) {
            sum = sum saturatingPlus (alphabet.sizes[minterms[i]].toULong() saturatingTimes weights[i].toULong())
        }
        return sum
    }

    /** A character of the minterm number [index] of those that were given. */
    class Choice(val index: Int, val codePoint: Int)
}
