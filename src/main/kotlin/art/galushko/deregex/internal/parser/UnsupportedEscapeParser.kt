package art.galushko.deregex.internal.parser

/**
 * Reads escapes that are valid in the dialect but that the library cannot generate from. Each is read to its end,
 * because a syntax error behind it takes precedence, and stands for an empty set in the tree that is never used.
 */
internal object UnsupportedEscapeParser {
    private const val ASCII_MAX: Int = 0x7F

    /** Returns `null` if the escape for [letter] has no special meaning in this place. */
    fun tryParse(cursor: ParserCursor, letter: Char, start: Int, inCharClass: Boolean): ParsedEscape? = when {
        cursor.isJava && inCharClass && letter in "GRX" ->
            cursor.syntaxError(start, "\\$letter is not valid inside a character class")
        letter == 'X' -> unsupported(cursor, start, "extended grapheme cluster")
        letter == 'G' -> {
            cursor.recordUnsupported(start, "previous match boundary")
            if (inCharClass) ParsedEscape.CharSet(AtomSets.EMPTY) else ParsedEscape.Assertion(AssertionKind.INPUT_START)
        }
        letter == 'N' && cursor.isJava -> parseCharacterName(cursor, start)
        letter == 'R' && cursor.isJava -> unsupported(cursor, start, "linebreak matcher \\R")
        letter in '1'..'9' -> {
            if (inCharClass) {
                cursor.syntaxError(start, "Illegal escape sequence \\$letter in character class")
            }
            unsupported(cursor, start, "backreference")
        }
        letter == 'k' && !inCharClass -> parseNamedBackreference(cursor, start)
        letter == 'q' && inCharClass && !cursor.isJava -> parseClassStrings(cursor, start)
        else -> null
    }

    /** Skips everything through the next [closer]. */
    fun skipBehind(cursor: ParserCursor, closer: Char, start: Int, errorDetail: String) {
        val end = cursor.pattern.indexOf(closer, cursor.pos)
        if (end < 0) {
            cursor.syntaxError(start, errorDetail)
        }
        cursor.pos = end + 1
    }

    private fun unsupported(cursor: ParserCursor, start: Int, feature: String): ParsedEscape {
        cursor.recordUnsupported(start, feature)
        return ParsedEscape.CharSet(AtomSets.EMPTY)
    }

    private fun parseNamedBackreference(cursor: ParserCursor, start: Int): ParsedEscape? {
        if (cursor.isJava) {
            cursor.skipTrivia()
        }
        if (!cursor.tryConsume('<')) {
            return null
        }
        skipBehind(cursor, '>', start, "Unclosed named backreference \\k<...>")
        return unsupported(cursor, start, "named backreference")
    }

    private fun parseClassStrings(cursor: ParserCursor, start: Int): ParsedEscape? {
        if (!cursor.tryConsume('{')) {
            return null
        }
        skipBehind(cursor, '}', start, "Unclosed \\q{...} string literal escape")
        return unsupported(cursor, start, "ECMA-262 v-flag string literal \\q{...}")
    }

    private fun parseCharacterName(cursor: ParserCursor, start: Int): ParsedEscape {
        cursor.skipTrivia()
        if (!cursor.tryConsume('{')) {
            cursor.syntaxError(start, "Expected '{' after \\N")
        }
        val name = readCharacterName(cursor, start)
        val codePoint = try {
            Character.codePointOf(name)
        } catch (_: IllegalArgumentException) {
            cursor.syntaxError(start, "Unknown or empty \\N{...} character name escape")
        }
        cursor.recordUnsupported(start, "named Unicode character escape \\N{...}")
        return ParsedEscape.Literal(codePoint)
    }

    /**
     * Reads the name through the closing brace. Java expands `\Q...\E` before it parses the pattern. That puts a
     * backslash before quoted punctuation, the closing brace included, and before a digit at the start of the quote.
     * No character name contains a backslash, so such a name is unknown.
     */
    private fun readCharacterName(cursor: ParserCursor, start: Int): String {
        val name = StringBuilder()
        var quoted = false
        var isFirstInQuote = false
        while (!cursor.isEof()) {
            val ch = cursor.advance()
            if (ch == '\\' && cursor.tryConsume(if (quoted) 'E' else 'Q')) {
                quoted = !quoted
                isFirstInQuote = quoted
                continue
            }
            if (quoted) {
                val staysPlain = ch.code > ASCII_MAX || ch.isLetter() || (ch.isDigit() && !isFirstInQuote)
                if (!staysPlain) {
                    name.append('\\')
                }
                isFirstInQuote = false
            }
            if (ch == '}') {
                return name.toString()
            }
            name.append(ch)
        }
        cursor.syntaxError(start, "Unclosed \\N{...} character name escape")
    }
}
