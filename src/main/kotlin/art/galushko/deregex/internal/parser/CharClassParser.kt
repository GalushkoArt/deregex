package art.galushko.deregex.internal.parser

/**
 * Reads `[...]`. Java classes can contain other classes and intersections, as in `[a-z&&[^aeiou]]`.
 *
 * `java.util.regex` does not treat every spelling of an intersection the way its documentation describes. Where its
 * result depends on such details, the class is reported as unsupported.
 */
internal class CharClassParser(private val cursor: ParserCursor) {
    private val ecmaSetOperations = EcmaSetOperations(cursor)

    /** Reads the class that opens at the position of the cursor, [depth] groups and classes deep. */
    fun parse(depth: Int): AtomSets {
        cursor.checkDepth(depth)
        val start = cursor.pos
        val negated = parseHeader()
        val builder = CharClassBuilder(cursor)
        while (true) {
            if (cursor.isJava) {
                cursor.skipTrivia()
            }
            if (cursor.isEof()) {
                cursor.syntaxError(start, "Unclosed character class")
            }
            when {
                cursor.peek() == ']' && !(cursor.isJava && builder.isEmpty) -> {
                    cursor.advance()
                    return builder.build(negated)
                }
                cursor.isJava && cursor.peek() == '[' -> builder.addNested(parse(depth + 1))
                cursor.isJava && isAtIntersection() -> parseIntersection(builder)
                else -> parseItem(builder, start)
            }
            cursor.skipComments()
        }
    }

    /** Reads the opening bracket and `^`. Returns whether the class is negated. */
    private fun parseHeader(): Boolean {
        cursor.advance() // consume '['
        cursor.skipEmptyQuotes()
        val negated = cursor.tryConsume('^')
        if (negated && cursor.isJava) {
            cursor.javaUsesSupplementarySearch = true
        }
        cursor.skipTrivia()
        return negated
    }

    private fun isAtIntersection(): Boolean = cursor.pattern.startsWith("&&", cursor.pos)

    private fun parseIntersection(builder: CharClassBuilder) {
        val operator = cursor.pos
        cursor.pos += 2
        if (!builder.hasMembers) {
            cursor.skipTrivia()
            if (cursor.isEof() || cursor.peek() == ']' || cursor.peek() == '&') {
                cursor.syntaxError(operator, "Empty intersection in character class")
            }
            builder.markLedByIntersection()
            return
        }
        if (isAmpersandAt(cursor.pos)) {
            cursor.recordUnsupported(operator, "ambiguous ampersand sequence in character class intersection")
        }
        builder.startNextOperand(operator)
    }

    private fun parseItem(builder: CharClassBuilder, classStart: Int) {
        cursor.workBudget.charge(1L)
        val start = cursor.pos
        if (!cursor.isJava && ecmaSetOperations.trySkip(builder)) {
            return
        }
        if (cursor.isJava && cursor.peek() == '&' && isUnsupportedAmpersand(builder)) {
            cursor.advance()
            builder.addUnknownItem()
            return
        }
        val rangeStart = builder.pendingLiteral
        if (cursor.peek() == '-' && rangeStart != null && !isTrailingHyphen()) {
            cursor.advance()
            cursor.skipComments()
            parseRangeEnd(builder, rangeStart, classStart)
            return
        }
        addItem(builder, parseAtom(inRangeEnd = false), start)
    }

    private fun addItem(builder: CharClassBuilder, item: ParsedEscape, start: Int) {
        when (item) {
            is ParsedEscape.Literal -> builder.addLiteral(item.codePoint, start)
            is ParsedEscape.Quote -> item.codePoints.forEach { codePoint -> builder.addLiteral(codePoint, start) }
            is ParsedEscape.CharSet -> builder.addEscapedSet(item.sets)
            is ParsedEscape.Assertion -> error("Escapes in a character class are never assertions")
        }
    }

    /**
     * Records why `java.util.regex` reads a single `&` in an unexpected way, if it does. Returns whether to skip the
     * character. Otherwise it is read as a literal, so that the syntax behind it is still checked.
     */
    private fun isUnsupportedAmpersand(builder: CharClassBuilder): Boolean {
        val isFollowedByComment = isFollowedByComment()
        val feature = when {
            builder.hasIntersection -> "ambiguous single '&' in character class intersection"
            isAmpersandAt(cursor.pos + 1) -> "ambiguous split '&&' in character class"
            isFollowedByComment -> "ambiguous single '&' followed by trivia in (?x) character class"
            else -> return false
        }
        cursor.recordUnsupported(cursor.pos, feature)
        return isFollowedByComment
    }

    /** Whether whitespace or a comment follows the current character, possibly behind empty quotes. */
    private fun isFollowedByComment(): Boolean = cursor.lookAhead {
        cursor.advance()
        cursor.skipEmptyQuotes()
        val before = cursor.pos
        cursor.skipComments()
        cursor.pos > before
    }

    /** Whether `&` is the next character at or behind [position] that is not trivia. */
    private fun isAmpersandAt(position: Int): Boolean = cursor.lookAhead {
        cursor.pos = position
        cursor.skipTrivia()
        !cursor.isEof() && cursor.peek() == '&'
    }

    /** Whether the hyphen at the position of the cursor is a literal, because no character that ends a range follows. */
    private fun isTrailingHyphen(): Boolean = cursor.lookAhead {
        cursor.advance()
        cursor.skipEmptyQuotes()
        cursor.isEof() || cursor.peek() == ']' || (cursor.isJava && cursor.peek() == '[')
    }

    private fun parseRangeEnd(builder: CharClassBuilder, rangeStart: Int, classStart: Int) {
        val rangeStartIndex = builder.pendingLiteralIndex
        if (cursor.isJava) {
            cursor.skipTrivia()
        }
        if (cursor.isEof()) {
            cursor.syntaxError(classStart, "Unclosed character class")
        }
        val endIndex = cursor.pos
        val codePoints = when (val end = parseAtom(inRangeEnd = true)) {
            is ParsedEscape.Literal -> intArrayOf(end.codePoint)
            is ParsedEscape.Quote -> end.codePoints
            else -> cursor.syntaxError(rangeStartIndex, "Character class range cannot end with shorthand class")
        }
        if (codePoints.isEmpty()) {
            cursor.syntaxError(classStart, "Unclosed character class")
        }
        if (codePoints[0] < rangeStart) {
            cursor.syntaxError(rangeStartIndex, "Reversed character range in character class")
        }
        builder.closeRange(codePoints[0])
        for (i in 1 until codePoints.size) {
            builder.addLiteral(codePoints[i], endIndex)
        }
    }

    private fun parseAtom(inRangeEnd: Boolean): ParsedEscape = when {
        cursor.peek() != '\\' -> ParsedEscape.Literal(cursor.readCodePoint())
        cursor.isJava && isVerticalTab(inRangeEnd) -> {
            cursor.pos += 2
            ParsedEscape.Literal('\u000B'.code)
        }
        else -> EscapeParser.parse(cursor, inCharClass = true)
    }

    /** Java reads `\v` as all vertical whitespace, except as either end of a range. */
    private fun isVerticalTab(inRangeEnd: Boolean): Boolean =
        cursor.pattern.startsWith("\\v", cursor.pos) && (inRangeEnd || isRangeStart())

    /** Whether a `-` follows the escape at the cursor. */
    private fun isRangeStart(): Boolean = cursor.lookAhead {
        cursor.pos += 2
        cursor.skipEmptyQuotes()
        !cursor.isEof() && cursor.peek() == '-'
    }
}
