package art.galushko.deregex.internal.parser

import art.galushko.deregex.internal.charset.RegexFlags

internal enum class GroupKind {
    /** A capturing or non-capturing group. Captures make no difference to the matched strings. */
    PLAIN,
    LOOKAHEAD,
    NEGATIVE_LOOKAHEAD,
    LOOKBEHIND,
    NEGATIVE_LOOKBEHIND,
}

/** What follows an opening parenthesis. */
internal sealed class GroupHeader {
    /** `(?i)` and the like, which change the flags of the rest of the enclosing group. */
    class InlineFlags(val flags: RegexFlags) : GroupHeader()

    /** The start of a group whose body is read under [flags]. */
    class Opening(
        val kind: GroupKind,
        val flags: RegexFlags,
        val name: String? = null,
    ) : GroupHeader()
}

/** Reads the start of a group up to the first character of its body, or a whole inline flag directive. */
internal object GroupHeaderParser {
    private const val ZERO_WIDTH_NON_JOINER: Int = 0x200C
    private const val ZERO_WIDTH_JOINER: Int = 0x200D

    fun parse(cursor: ParserCursor): GroupHeader {
        val groupStart = cursor.pos
        cursor.advance() // consume '('
        if (cursor.isJava) {
            cursor.skipTrivia()
        }
        if (!cursor.tryConsume('?')) {
            return opening(cursor, GroupKind.PLAIN)
        }
        cursor.skipEmptyQuotes()
        if (cursor.isEof()) {
            cursor.syntaxError(groupStart, "Unclosed group header '(?'")
        }
        val kind = when (cursor.peek()) {
            ':' -> GroupKind.PLAIN
            '=' -> GroupKind.LOOKAHEAD
            '!' -> GroupKind.NEGATIVE_LOOKAHEAD
            '>' -> {
                cursor.recordUnsupported(groupStart, "atomic group")
                GroupKind.PLAIN
            }
            '|', 'R' -> {
                cursor.recordUnsupported(groupStart, "PCRE group construct")
                GroupKind.PLAIN
            }
            '(' -> {
                // The condition of `(?(1)a|b)` is read like a group.
                cursor.recordUnsupported(groupStart, "PCRE group construct")
                return opening(cursor, GroupKind.PLAIN)
            }
            '<' -> return parseLookbehindOrName(cursor, groupStart)
            else -> return parseInlineFlags(cursor, groupStart)
        }
        cursor.advance()
        return opening(cursor, kind)
    }

    private fun opening(cursor: ParserCursor, kind: GroupKind, name: String? = null): GroupHeader.Opening =
        GroupHeader.Opening(kind, cursor.activeFlags, name)

    private fun parseLookbehindOrName(cursor: ParserCursor, groupStart: Int): GroupHeader {
        cursor.advance() // consume '<'
        if (cursor.isJava) {
            cursor.skipTrivia()
        }
        if (cursor.isEof()) {
            cursor.syntaxError(groupStart, "Incomplete group header '(?<'")
        }
        return when {
            cursor.tryConsume('=') -> opening(cursor, GroupKind.LOOKBEHIND)
            cursor.tryConsume('!') -> opening(cursor, GroupKind.NEGATIVE_LOOKBEHIND)
            else -> opening(cursor, GroupKind.PLAIN, name = readGroupName(cursor, groupStart))
        }
    }

    private fun readGroupName(cursor: ParserCursor, groupStart: Int): String {
        val name = StringBuilder()
        while (true) {
            if (cursor.isJava) {
                cursor.skipTrivia()
            }
            if (cursor.isEof() || cursor.peek() == '>') {
                break
            }
            val codePoint = if (!cursor.isJava && cursor.peek() == '\\') {
                readEscapeInGroupName(cursor, groupStart)
            } else {
                cursor.readCodePoint()
            }
            if (!isGroupNamePart(codePoint, isFirst = name.isEmpty(), cursor.isJava)) {
                cursor.syntaxError(groupStart, "Invalid character in named capturing group")
            }
            name.appendCodePoint(codePoint)
        }
        if (name.isEmpty() || !cursor.tryConsume('>')) {
            cursor.syntaxError(groupStart, "Invalid or unclosed named group")
        }
        return name.toString()
    }

    private fun readEscapeInGroupName(cursor: ParserCursor, groupStart: Int): Int {
        val escapeStart = cursor.pos
        cursor.advance() // consume '\'
        if (!cursor.tryConsume('u')) {
            cursor.syntaxError(groupStart, "Invalid escape in named capturing group")
        }
        return NumericEscapeParser.parseUnicode(cursor, escapeStart)
    }

    private fun isGroupNamePart(codePoint: Int, isFirst: Boolean, isJava: Boolean): Boolean {
        val isLetter = codePoint in 'a'.code..'z'.code || codePoint in 'A'.code..'Z'.code
        return when {
            isJava -> isLetter || (!isFirst && codePoint in '0'.code..'9'.code)
            codePoint == '$'.code || codePoint == '_'.code -> true
            isFirst -> Character.isUnicodeIdentifierStart(codePoint)
            else ->
                codePoint == ZERO_WIDTH_NON_JOINER ||
                    codePoint == ZERO_WIDTH_JOINER ||
                    (Character.isUnicodeIdentifierPart(codePoint) && !Character.isIdentifierIgnorable(codePoint))
        }
    }

    /** Reads `(?imsx-imsx)` or the header of `(?imsx-imsx:...)`. */
    private fun parseInlineFlags(cursor: ParserCursor, groupStart: Int): GroupHeader {
        var flags = cursor.activeFlags
        var named = RegexFlags.NONE
        var negating = false
        var hasFlag = false
        while (true) {
            if (cursor.isJava) {
                cursor.skipTrivia(flags)
            }
            if (cursor.isEof()) {
                cursor.syntaxError(groupStart, "Unclosed inline flag group")
            }
            val ch = cursor.advance()
            when {
                ch == ')' && !hasFlag && !cursor.isJava ->
                    cursor.syntaxError(groupStart, "Empty inline flag directive")
                ch == ')' -> return GroupHeader.InlineFlags(flags)
                ch == ':' && !hasFlag && negating && !cursor.isJava ->
                    cursor.syntaxError(groupStart, "Empty negated inline flag group")
                ch == ':' -> return GroupHeader.Opening(GroupKind.PLAIN, flags)
                ch == '-' && !negating -> negating = true
                else -> {
                    val flag = parseFlag(cursor, ch, groupStart)
                    if (!cursor.isJava && named intersect flag != RegexFlags.NONE) {
                        cursor.syntaxError(groupStart, "Repeated inline flag '$ch'")
                    }
                    named += flag
                    flags = if (negating) flags - flag else flags + flag
                    hasFlag = true
                }
            }
        }
    }

    private fun parseFlag(cursor: ParserCursor, letter: Char, groupStart: Int): RegexFlags = when (letter) {
        'i' -> RegexFlags.IGNORE_CASE
        'm' -> RegexFlags.MULTILINE
        's' -> RegexFlags.DOT_ALL
        'x' -> RegexFlags.COMMENTS
        'u' -> javaOnlyFlag(cursor, letter, groupStart, RegexFlags.UNICODE_CASE)
        'U' -> javaOnlyFlag(cursor, letter, groupStart, RegexFlags.UNICODE_CLASSES + RegexFlags.UNICODE_CASE)
        'd' -> javaOnlyFlag(cursor, letter, groupStart, RegexFlags.UNIX_LINES)
        else -> cursor.syntaxError(groupStart, "Unknown inline flag '$letter'")
    }

    private fun javaOnlyFlag(cursor: ParserCursor, letter: Char, groupStart: Int, flag: RegexFlags): RegexFlags {
        if (cursor.isJava) {
            return flag
        }
        cursor.recordUnsupported(groupStart, "Java (?$letter) flag in ECMA-262")
        return RegexFlags.NONE
    }
}
