package art.galushko.deregex.internal.parser

/** How often an atom repeats. [max] is `null` if there is no upper bound. */
internal class Quantifier(
    val min: Int,
    val max: Int?,
    val startIndex: Int,
)

/**
 * Reads `*`, `+`, `?`, `{n}`, `{n,}`, and `{n,m}` with an optional `?` or `+` behind them. A reluctant quantifier
 * matches the same strings as a greedy one. A possessive quantifier does not, so it is unsupported.
 */
internal object QuantifierParser {
    /** Reads the quantifier at the position of [cursor], if there is one. */
    fun tryParse(cursor: ParserCursor): Quantifier? {
        if (cursor.isEof()) {
            return null
        }
        val start = cursor.pos
        val quantifier = when (cursor.peek()) {
            '*' -> Quantifier(0, null, start).also { cursor.advance() }
            '+' -> Quantifier(1, null, start).also { cursor.advance() }
            '?' -> Quantifier(0, 1, start).also { cursor.advance() }
            '{' -> parseBraces(cursor) ?: return null
            else -> return null
        }
        parseMode(cursor)
        cursor.skipTrivia()
        if (isAtQuantifier(cursor)) {
            cursor.syntaxError(cursor.pos, "Stacked quantifier is not allowed")
        }
        return quantifier
    }

    fun isAtQuantifier(cursor: ParserCursor): Boolean {
        if (cursor.isEof()) {
            return false
        }
        return when (cursor.peek()) {
            '*', '+', '?' -> true
            '{' -> cursor.lookAhead { readBounds(cursor) } != null
            else -> false
        }
    }

    private fun parseMode(cursor: ParserCursor) {
        cursor.skipTrivia()
        if (cursor.tryConsume('?')) {
            return
        }
        val modeStart = cursor.pos
        if (cursor.tryConsume('+')) {
            cursor.recordUnsupported(modeStart, "possessive quantifier")
        }
    }

    /** Returns `null` if the brace is a literal, which only ECMA-262 allows. */
    private fun parseBraces(cursor: ParserCursor): Quantifier? {
        val start = cursor.pos
        val bounds = readBounds(cursor)
        if (bounds == null) {
            if (cursor.isJava) {
                cursor.syntaxError(start, "Illegal repetition quantifier")
            }
            cursor.pos = start
            return null
        }
        val (min, max) = bounds
        if (max != null && min > max) {
            cursor.syntaxError(start, "Reversed quantifier bounds {${min.digits},${max.digits}}")
        }
        return Quantifier(toInt(cursor, min, start), max?.let { bound -> toInt(cursor, bound, start) }, start)
    }

    private fun toInt(cursor: ParserCursor, bound: Bound, start: Int): Int {
        val value = bound.digits.toIntOrNull()
        if (value == null && cursor.isJava) {
            cursor.syntaxError(start, "Quantifier bound exceeds Int.MAX_VALUE")
        }
        return value ?: Int.MAX_VALUE
    }

    /** Reads a whole `{n}`, `{n,}`, or `{n,m}`. Returns `null` somewhere behind the brace if it is none of them. */
    private fun readBounds(cursor: ParserCursor): Pair<Bound, Bound?>? {
        cursor.advance() // consume '{'
        cursor.skipEmptyQuotes()
        val min = readBound(cursor) ?: return null
        cursor.skipTrivia()
        if (cursor.tryConsume('}')) {
            return min to min
        }
        if (!cursor.tryConsume(',')) {
            return null
        }
        cursor.skipTrivia()
        if (cursor.tryConsume('}')) {
            return min to null
        }
        val max = readBound(cursor) ?: return null
        cursor.skipTrivia()
        return if (cursor.tryConsume('}')) min to max else null
    }

    private fun readBound(cursor: ParserCursor): Bound? {
        val digits = StringBuilder()
        while (!cursor.isEof() && cursor.peek() in '0'..'9') {
            digits.append(cursor.advance())
            if (cursor.isJava) {
                cursor.skipTrivia()
            }
        }
        return if (digits.isEmpty()) null else Bound(digits.toString().trimStart('0').ifEmpty { "0" })
    }

    /** A decimal number of any size without leading zeros. */
    private class Bound(val digits: String) : Comparable<Bound> {
        override fun compareTo(other: Bound): Int =
            compareValuesBy(this, other, { bound -> bound.digits.length }, { bound -> bound.digits })
    }
}
