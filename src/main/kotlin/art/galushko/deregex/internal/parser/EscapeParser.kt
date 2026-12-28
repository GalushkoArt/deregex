package art.galushko.deregex.internal.parser

import art.galushko.deregex.internal.collections.IntBuffer

/** Reads one backslash escape. Which escapes exist and what they mean depends on the dialect. */
internal object EscapeParser {
    private const val BELL: Int = 0x0007
    private const val BACKSPACE: Int = 0x0008
    private const val ESCAPE: Int = 0x001B

    fun parse(cursor: ParserCursor, inCharClass: Boolean): ParsedEscape {
        val start = cursor.pos
        cursor.advance() // consume '\'
        if (cursor.isEof()) {
            cursor.syntaxError(start, "Trailing lone backslash")
        }
        return when (val ch = cursor.advance()) {
            'n' -> literal('\n')
            't' -> literal('\t')
            'r' -> literal('\r')
            'f' -> ParsedEscape.Literal('\u000C'.code)
            'a' -> ParsedEscape.Literal(if (cursor.isJava) BELL else ch.code)
            'e' -> ParsedEscape.Literal(if (cursor.isJava) ESCAPE else ch.code)
            'x' -> ParsedEscape.Literal(NumericEscapeParser.parseHex(cursor, start))
            'u' -> ParsedEscape.Literal(NumericEscapeParser.parseUnicode(cursor, start))
            '0' -> ParsedEscape.Literal(NumericEscapeParser.parseOctal(cursor, start))
            'c' -> ParsedEscape.Literal(NumericEscapeParser.parseControl(cursor, start))
            'd', 'D', 'w', 'W', 's', 'S' -> ParsedEscape.CharSet(ClassEscapeParser.parseShorthand(cursor, ch))
            'h', 'H', 'v', 'V' -> parseHorizontalOrVerticalSpace(cursor, ch)
            'p', 'P' -> ParsedEscape.CharSet(ClassEscapeParser.parseProperty(cursor, negated = ch == 'P', start))
            'b' -> if (inCharClass) parseBackspace(cursor, start) else parseWordBoundary(cursor, start)
            'B', 'A', 'Z', 'z' -> if (inCharClass) identity(cursor, ch, start) else ParsedEscape.Assertion(assertionKind(ch))
            'Q', 'E' -> parseQuote(cursor, ch, start)
            else -> UnsupportedEscapeParser.tryParse(cursor, ch, start, inCharClass) ?: identity(cursor, ch, start)
        }
    }

    /** `\*` and the like, which stand for the escaped character itself. Java reserves all ASCII letters. */
    private fun identity(cursor: ParserCursor, ch: Char, start: Int): ParsedEscape {
        if (cursor.isJava && (ch in 'A'..'Z' || ch in 'a'..'z')) {
            cursor.syntaxError(start, "Illegal escape sequence \\$ch")
        }
        return ParsedEscape.Literal(cursor.completeCodePoint(ch, start))
    }

    private fun literal(ch: Char): ParsedEscape = ParsedEscape.Literal(ch.code)

    private fun parseHorizontalOrVerticalSpace(cursor: ParserCursor, ch: Char): ParsedEscape = when {
        cursor.isJava -> ParsedEscape.CharSet(ClassEscapeParser.parseShorthand(cursor, ch))
        ch == 'v' -> literal('\u000B')
        else -> literal(ch)
    }

    private fun parseBackspace(cursor: ParserCursor, start: Int): ParsedEscape {
        if (cursor.isJava) {
            cursor.syntaxError(start, "\\b is not valid inside a character class")
        }
        return ParsedEscape.Literal(BACKSPACE)
    }

    private fun parseWordBoundary(cursor: ParserCursor, start: Int): ParsedEscape {
        if (cursor.tryConsume('{')) {
            UnsupportedEscapeParser.skipBehind(cursor, '}', start, "Unclosed \\b{...} boundary")
            cursor.recordUnsupported(start, "extended word boundary")
        }
        return ParsedEscape.Assertion(AssertionKind.WORD_BOUNDARY)
    }

    private fun assertionKind(letter: Char): AssertionKind = when (letter) {
        'A' -> AssertionKind.INPUT_START
        'Z' -> AssertionKind.INPUT_END_OR_FINAL_TERMINATOR
        'z' -> AssertionKind.INPUT_END
        else -> AssertionKind.NON_WORD_BOUNDARY
    }

    private fun parseQuote(cursor: ParserCursor, ch: Char, start: Int): ParsedEscape {
        if (!cursor.isJava) {
            return literal(ch)
        }
        if (ch == 'E') {
            cursor.syntaxError(start, "Unmatched \\E escape")
        }
        val quoted = IntBuffer()
        while (!cursor.isEof() && !cursor.pattern.startsWith("\\E", cursor.pos)) {
            cursor.workBudget.charge(1L)
            quoted.add(cursor.readCodePoint())
        }
        cursor.skipThroughQuoteEnd()
        return ParsedEscape.Quote(quoted.toArray())
    }
}
