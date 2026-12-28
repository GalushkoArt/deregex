package art.galushko.deregex.testsupport

import art.galushko.deregex.CharOrdering
import art.galushko.deregex.MatchMode
import java.util.Locale
import java.util.regex.Pattern

/**
 * Lists what a pattern matches by asking `java.util.regex` about every string over a small alphabet.
 * The result says nothing about characters outside that alphabet.
 */
internal object BruteForceOracle {
    private val READABLE_ORDER: List<IntRange> = listOf(
        // ASCII letters and digits, then ASCII punctuation, then the space.
        'a'.code..'z'.code,
        'A'.code..'Z'.code,
        '0'.code..'9'.code,
        0x21..0x2F,
        0x3A..0x40,
        0x5B..0x60,
        0x7B..0x7E,
        0x20..0x20,
        // Latin-1 letters, lower case first, then Latin-1 symbols, then the rest of Unicode.
        0xE0..0xF6,
        0xF8..0xFF,
        0xDF..0xDF,
        0xC0..0xD6,
        0xD8..0xDE,
        0xA1..0xBF,
        0xD7..0xD7,
        0xF7..0xF7,
        0x0100..0x2027,
        0x202A..0xD7FF,
        0xE000..0x10FFFF,
        // LF, CR, TAB, FF, VT, NBSP, LS, PS, and NEL.
        0x0A..0x0A,
        0x0D..0x0D,
        0x09..0x09,
        0x0C..0x0C,
        0x0B..0x0B,
        0xA0..0xA0,
        0x2028..0x2029,
        0x85..0x85,
        // The other control characters.
        0x00..0x08,
        0x0E..0x1F,
        0x7F..0x84,
        0x86..0x9F,
    )

    /** All matching strings of up to [maxLength] UTF-16 units: shorter ones first, equal lengths in the order of [ordering]. */
    fun matchingStrings(
        pattern: String,
        alphabet: String,
        maxLength: Int,
        matchMode: MatchMode = MatchMode.FULL,
        ordering: CharOrdering = CharOrdering.READABLE,
    ): List<String> {
        val compiled = Pattern.compile(pattern)
        return allStrings(alphabet, maxLength, ordering).filter { value -> PatternOracle.matches(compiled, value, matchMode) }
    }

    /** Every string over [alphabet] of up to [maxLength] UTF-16 units, in the same order. */
    fun allStrings(alphabet: String, maxLength: Int, ordering: CharOrdering = CharOrdering.READABLE): List<String> {
        val characters = sortedCharacters(alphabet, ordering)
        val byLength = arrayListOf(listOf(""))
        for (length in 1..maxLength) {
            byLength += characters.flatMap { first ->
                byLength.getOrNull(length - first.length).orEmpty().map { rest -> first + rest }
            }
        }
        return byLength.flatten()
    }

    /** Position of [codePoint] in the documented readable order. The order is spelled out here to be independent of the library. */
    fun readableRank(codePoint: Int): Int {
        requireScalarValue(codePoint)
        val before = READABLE_ORDER.takeWhile { range -> codePoint !in range }
        return before.sumOf { range -> range.last - range.first + 1 } + codePoint - READABLE_ORDER[before.size].first
    }

    private fun sortedCharacters(alphabet: String, ordering: CharOrdering): List<String> {
        val codePoints = alphabet.codePoints().distinct().toArray().toList()
        codePoints.forEach(::requireScalarValue)
        val sorted = when (ordering) {
            CharOrdering.CODE_POINT -> codePoints.sorted()
            CharOrdering.READABLE -> codePoints.sortedBy(::readableRank)
        }
        return sorted.map(Character::toString)
    }

    private fun requireScalarValue(codePoint: Int) {
        require(codePoint in 0..Character.MAX_CODE_POINT && codePoint !in 0xD800..0xDFFF) {
            "U+%04X is a surrogate or not a code point".format(Locale.ROOT, codePoint)
        }
    }
}
