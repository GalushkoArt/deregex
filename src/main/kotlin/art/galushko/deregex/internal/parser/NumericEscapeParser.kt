package art.galushko.deregex.internal.parser

import art.galushko.deregex.internal.charset.CodePointRangeSet

/** Reads escapes that name a character by its number, behind the letter that introduces them. */
internal object NumericEscapeParser {
    private const val ASCII_MAX: Int = 0x7F
    private const val HEX_RADIX: Int = 16
    private const val OCTAL_RADIX: Int = 8

    /** An octal escape has a third digit only if the value stays within one byte. */
    private const val MAX_FIRST_OF_THREE_OCTAL_DIGITS: Int = 3
    private const val HEX_ESCAPE_DIGITS: Int = 2
    private const val UNICODE_ESCAPE_DIGITS: Int = 4

    /** Java maps the character after `\c` by flipping this bit. */
    private const val JAVA_CONTROL_BIT: Int = 0x40
    private const val ECMA_CONTROL_MODULUS: Int = 32

    /** `\xHH`, and `\x{H...}` in Java. */
    fun parseHex(cursor: ParserCursor, start: Int): Int {
        if (cursor.isJava) {
            cursor.skipTrivia()
        }
        if (!cursor.tryConsume('{')) {
            return readHexDigits(cursor, HEX_ESCAPE_DIGITS) ?: invalidHex(cursor, start)
        }
        if (!cursor.isJava) {
            cursor.syntaxError(start, "\\x{...} is not valid in ECMA-262 dialect")
        }
        return readBracedHex(cursor, start)
    }

    /** `\uHHHH`, two of them for a surrogate pair, and `\u{H...}` in ECMA-262. */
    fun parseUnicode(cursor: ParserCursor, start: Int): Int {
        if (cursor.tryConsume('{')) {
            if (cursor.isJava) {
                cursor.syntaxError(start, "\\u{...} is not valid in Java dialect")
            }
            return readBracedHex(cursor, start)
        }
        val unit = readHexDigits(cursor, UNICODE_ESCAPE_DIGITS) ?: invalidHex(cursor, start)
        val char = unit.toChar()
        if (Character.isHighSurrogate(char)) {
            val low = readEscapedLowSurrogate(cursor)
            if (low != null) {
                return Character.toCodePoint(char, low)
            }
            cursor.recordUnsupported(start, "unpaired high surrogate")
        } else if (Character.isLowSurrogate(char)) {
            cursor.recordUnsupported(start, "unpaired low surrogate")
        }
        return unit
    }

    /** `\0`, followed by up to three octal digits in Java. */
    fun parseOctal(cursor: ParserCursor, start: Int): Int {
        if (!cursor.isJava) {
            if (!cursor.isEof() && cursor.peek() in '0'..'9') {
                cursor.syntaxError(start, "Legacy octal escape \\0 followed by digit is invalid in ECMA-262")
            }
            return 0
        }
        val first = readOctalDigit(cursor) ?: cursor.syntaxError(start, "Incomplete or invalid octal escape \\0")
        val second = readOctalDigit(cursor) ?: return first
        val value = first * OCTAL_RADIX + second
        if (first > MAX_FIRST_OF_THREE_OCTAL_DIGITS) {
            return value
        }
        val third = readOctalDigit(cursor) ?: return value
        return value * OCTAL_RADIX + third
    }

    /** `\cX`. */
    fun parseControl(cursor: ParserCursor, start: Int): Int {
        if (cursor.isJava) {
            cursor.skipTrivia()
            if (isAtQuote(cursor)) {
                return parseQuotedControl(cursor, start)
            }
        }
        if (cursor.isEof()) {
            cursor.syntaxError(start, "Incomplete control escape \\c")
        }
        if (cursor.isJava) {
            return cursor.readCodePoint() xor JAVA_CONTROL_BIT
        }
        val letter = cursor.readCodePoint()
        if (letter !in 'A'.code..'Z'.code && letter !in 'a'.code..'z'.code) {
            cursor.syntaxError(start, "Invalid ECMA control escape \\c${Character.toString(letter)}")
        }
        return letter % ECMA_CONTROL_MODULUS
    }

    /** Whether one or more backslashes and a `Q` come next. */
    private fun isAtQuote(cursor: ParserCursor): Boolean {
        val letter = cursor.pos + countBackslashes(cursor)
        return letter > cursor.pos && letter < cursor.pattern.length && cursor.pattern[letter] == 'Q'
    }

    private fun countBackslashes(cursor: ParserCursor): Int {
        var count = 0
        while (cursor.hasRemaining(count + 1) && cursor.peek(count) == '\\') {
            count++
        }
        return count
    }

    /**
     * Reads `\c\Q...\E`. Java expands the quote first, so what follows `\c` depends on how the quoted text is
     * escaped. That is reported as unsupported, unless the expanded text is not valid at all.
     */
    private fun parseQuotedControl(cursor: ParserCursor, start: Int): Int {
        val backslashes = countBackslashes(cursor)
        if (backslashes % 2 == 0) {
            cursor.syntaxError(cursor.pos + backslashes - 1, "Illegal escape sequence \\Q")
        }
        cursor.pos += backslashes - 1
        cursor.skipEmptyQuotes()
        if (cursor.isEof()) {
            cursor.syntaxError(start, "Trailing lone backslash after \\c")
        }
        if (cursor.pattern.startsWith("\\Q", cursor.pos)) {
            cursor.pos += 2
            if (cursor.isEof()) {
                cursor.syntaxError(start, if (backslashes == 1) "Incomplete control escape \\c" else "Trailing lone backslash after \\c")
            }
            cursor.skipThroughQuoteEnd()
        } else {
            if (cursor.peek() == 'Q') {
                cursor.syntaxError(cursor.pos, "Illegal escape sequence \\Q")
            }
            cursor.advance()
        }
        cursor.recordUnsupported(start, "quoted sequence \\Q directly after \\c control escape")
        return 0
    }

    private fun readOctalDigit(cursor: ParserCursor): Int? {
        val before = cursor.pos
        cursor.skipTrivia()
        if (!cursor.isEof() && cursor.peek() in '0'..'7') {
            return cursor.advance() - '0'
        }
        cursor.pos = before
        return null
    }

    /** Reads the second half of an escaped surrogate pair, or nothing if there is none. */
    private fun readEscapedLowSurrogate(cursor: ParserCursor): Char? {
        val before = cursor.pos
        if (cursor.isJava) {
            cursor.skipTrivia()
        }
        if (cursor.tryConsume('\\') && cursor.tryConsume('u')) {
            val low = readHexDigits(cursor, UNICODE_ESCAPE_DIGITS)?.toChar()
            if (low != null && Character.isLowSurrogate(low)) {
                return low
            }
        }
        cursor.pos = before
        return null
    }

    /** Reads the digits and the closing brace. */
    private fun readBracedHex(cursor: ParserCursor, start: Int): Int {
        var value = 0
        var hasDigits = false
        while (true) {
            if (cursor.isJava) {
                cursor.skipTrivia()
            }
            if (cursor.isEof() || cursor.peek() == '}') {
                break
            }
            val digit = hexValue(cursor.advance())
                ?: cursor.syntaxError(start, "Invalid hexadecimal digit in braced escape")
            hasDigits = true
            value = value * HEX_RADIX + digit
            if (value > CodePointRangeSet.MAX_CODE_POINT) {
                cursor.syntaxError(start, "Hex escape out of Unicode range")
            }
        }
        if (!hasDigits || !cursor.tryConsume('}')) {
            cursor.syntaxError(start, "Unclosed or empty braced hex escape")
        }
        if (CodePointRangeSet.isSurrogate(value)) {
            cursor.recordUnsupported(start, "surrogate code point in braced escape")
        }
        return value
    }

    private fun readHexDigits(cursor: ParserCursor, count: Int): Int? {
        var value = 0
        repeat(count) {
            if (cursor.isJava) {
                cursor.skipTrivia()
            }
            if (cursor.isEof()) {
                return null
            }
            val digit = hexValue(cursor.advance()) ?: return null
            value = value * HEX_RADIX + digit
        }
        return value
    }

    /** Accepts ASCII digits only, unlike [Character.digit]. */
    private fun hexValue(ch: Char): Int? = if (ch.code <= ASCII_MAX) ch.digitToIntOrNull(HEX_RADIX) else null

    private fun invalidHex(cursor: ParserCursor, start: Int): Nothing =
        cursor.syntaxError(start, "Incomplete or invalid hexadecimal escape")
}
