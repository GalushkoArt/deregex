package art.galushko.deregex.internal.parser

import art.galushko.deregex.internal.charset.RegexFlags

private const val EMPTY_QUOTE: String = "\\Q\\E"
private const val ESCAPE_LENGTH: Int = 2

/**
 * Skips what the dialect ignores between two tokens: whitespace and comments under `(?x)`, and in Java also the empty
 * quote `\Q\E`, which `java.util.regex` removes before it parses the pattern.
 */
internal fun ParserCursor.skipTrivia(flags: RegexFlags = activeFlags) {
    do {
        val before = pos
        skipComments(flags)
        skipEmptyQuotes()
    } while (pos != before)
}

internal fun ParserCursor.skipEmptyQuotes() {
    while (isJava && pattern.startsWith(EMPTY_QUOTE, pos)) {
        pos += EMPTY_QUOTE.length
    }
}

/** Skips whitespace and `#` comments if `(?x)` is on. */
internal fun ParserCursor.skipComments(flags: RegexFlags = activeFlags) {
    if (!flags.hasComments) {
        return
    }
    while (!isEof()) {
        when {
            isCommentWhitespace(peek()) -> advance()
            peek() == '#' -> skipLineComment(flags.hasUnixLines)
            else -> return
        }
    }
}

/** Moves behind the next `\E`, or to the end of the pattern if there is none. */
internal fun ParserCursor.skipThroughQuoteEnd() {
    val quoteEnd = pattern.indexOf("\\E", pos)
    pos = if (quoteEnd >= 0) quoteEnd + ESCAPE_LENGTH else pattern.length
}

/**
 * Java removes `\Q...\E` before it looks for comments. A quote that opens in a comment and closes behind it therefore
 * turns the text in between into literals, which is reported as unsupported.
 */
private fun ParserCursor.skipLineComment(unixLines: Boolean) {
    var openQuote = -1
    while (!isEof() && !endsLineComment(peek(), isJava, unixLines)) {
        openQuote = skipInComment(openQuote)
    }
    if (!isEof() && !(isJava && isUnicodeLineTerminator(peek()))) {
        advance()
    }
    if (openQuote >= 0) {
        recordUnsupported(openQuote, "quoted sequence \\Q spanning end of (?x) comment")
        skipThroughQuoteEnd()
    }
}

/** Moves behind a character, or behind an escape that Java would read. Returns where a quote is open, or -1. */
private fun ParserCursor.skipInComment(openQuote: Int): Int {
    val escaped = if (isJava && peek() == '\\' && hasRemaining(ESCAPE_LENGTH)) peek(1) else null
    val isRead = if (openQuote >= 0) escaped == 'E' else escaped == 'Q' || escaped == '\\'
    if (!isRead) {
        advance()
        return openQuote
    }
    val quote = if (escaped == 'Q') pos else -1
    pos += ESCAPE_LENGTH
    return quote
}

private fun endsLineComment(ch: Char, isJava: Boolean, unixLines: Boolean): Boolean = when (ch) {
    '\n' -> true
    '\r', '\u2028', '\u2029' -> !unixLines
    '\u0085' -> isJava && !unixLines
    else -> false
}

private fun isUnicodeLineTerminator(ch: Char): Boolean = ch == '\u0085' || ch == '\u2028' || ch == '\u2029'

private fun isCommentWhitespace(ch: Char): Boolean = ch == ' ' || ch in '\t'..'\r'
