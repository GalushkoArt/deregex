package art.galushko.deregex.internal.parser

import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.charset.CodePointRangeSet

/** What the parser learned about a pattern whose syntax is valid. */
internal class ParsedPattern(
    val ast: RegexAst,
    /** The leftmost feature that the library does not support. The tree is incomplete if there is one. */
    val firstUnsupported: UnsupportedFeature?,
    /** See [ParserCursor.javaUsesSupplementarySearch]. */
    val javaUsesSupplementarySearch: Boolean,
)

/**
 * Parser for both dialects.
 *
 * It throws on a syntax error or an exceeded limit where it finds one. An unsupported feature is only recorded, so that a
 * syntax error behind it is still found.
 *
 * The groups around the current position are kept in a list and not on the call stack, so that a deeply nested pattern
 * works on a thread with a small stack.
 */
internal class RegexParser private constructor(private val cursor: ParserCursor) {
    private val charClasses = CharClassParser(cursor)
    private val groupNames = GroupNames(uniquePerBranch = !cursor.isJava)

    /** The whole pattern and the groups inside it that are not closed yet, from the outside in. */
    private val openGroups = arrayListOf(OpenGroup(cursor, GroupKind.PLAIN, start = 0, groupNames.mark()))

    private fun parsePattern(): ParsedPattern {
        cursor.skipTrivia()
        while (!cursor.isEof()) {
            when (cursor.peek()) {
                '(' -> openGroup()
                '|' -> startBranch()
                ')' -> closeGroup()
                else -> parseTerm(openGroups.last().branch)
            }
            cursor.skipTrivia()
        }
        val outermost = openGroups.removeLast()
        if (openGroups.isNotEmpty()) {
            cursor.syntaxError(outermost.start, "Unclosed group")
        }
        return ParsedPattern(endAlternation(outermost), cursor.firstUnsupported, cursor.javaUsesSupplementarySearch)
    }

    /** Reads the start of a group, or an inline flag directive. */
    private fun openGroup() {
        openGroups.last().branch.endLiteralRun()
        val start = cursor.pos
        when (val header = GroupHeaderParser.parse(cursor)) {
            is GroupHeader.InlineFlags -> cursor.activeFlags = header.flags
            is GroupHeader.Opening -> {
                if (header.name != null && !groupNames.declare(header.name)) {
                    cursor.syntaxError(start, "Duplicate named capturing group '${header.name}'")
                }
                cursor.checkDepth(openGroups.size)
                cursor.chargeNode()
                openGroups.add(OpenGroup(cursor, header.kind, start, groupNames.mark()))
                cursor.activeFlags = header.flags
            }
        }
    }

    private fun startBranch() {
        cursor.advance()
        val group = openGroups.last()
        group.endBranch()
        cursor.chargeNode()
        groupNames.releaseSince(group.branchNames)
        group.branchNames = groupNames.mark()
    }

    private fun closeGroup() {
        if (openGroups.size == 1) {
            cursor.syntaxError(cursor.pos, "Unmatched closing parenthesis")
        }
        cursor.advance()
        val group = openGroups.removeLast()
        val body = endAlternation(group)
        cursor.activeFlags = group.outerFlags
        val sequence = openGroups.last().branch
        if (group.kind == GroupKind.PLAIN) {
            addAtom(sequence, body)
        } else {
            addZeroWidth(sequence, lookaround(group.kind, body, group.start))
        }
    }

    private fun endAlternation(group: OpenGroup): RegexAst {
        group.endBranch()
        if (group.branches.size == 1) {
            return group.branches.single()
        }
        groupNames.takeSince(group.names)
        cursor.astMemory.charge(AstMemory.LIST_NODE_BYTES)
        return RegexAst.Alternation(group.branches)
    }

    /** Reads anything but the start or the end of a group or branch. */
    private fun parseTerm(sequence: SequenceBuilder) {
        val start = cursor.pos
        when (val ch = cursor.peek()) {
            '[' -> {
                cursor.chargeNode()
                cursor.astMemory.charge(CLASS_SET_BYTES)
                addCharSet(sequence, charClasses.parse(depth = openGroups.size), start)
            }
            '.' -> {
                cursor.advance()
                cursor.chargeNode()
                addCharSet(sequence, cursor.charSets.dot(), start, isDot = true)
            }
            '^' -> {
                cursor.advance()
                addAssertion(sequence, AssertionKind.CARET, start)
            }
            '$' -> {
                cursor.advance()
                addAssertion(sequence, AssertionKind.DOLLAR, start)
            }
            '\\' -> parseEscape(sequence)
            '*', '+', '?' -> cursor.syntaxError(start, "Dangling quantifier '$ch'")
            else -> {
                if (ch == '{' && QuantifierParser.tryParse(cursor) != null) {
                    cursor.syntaxError(start, "Dangling quantifier")
                }
                addLiteral(sequence, cursor.readCodePoint(), start)
            }
        }
    }

    private fun lookaround(kind: GroupKind, body: RegexAst, start: Int): RegexAst = RegexAst.Lookaround(
        body = body,
        positive = kind == GroupKind.LOOKAHEAD || kind == GroupKind.LOOKBEHIND,
        lookahead = kind == GroupKind.LOOKAHEAD || kind == GroupKind.NEGATIVE_LOOKAHEAD,
        startIndex = start,
    )

    private fun parseEscape(sequence: SequenceBuilder) {
        val start = cursor.pos
        when (val escape = EscapeParser.parse(cursor, inCharClass = false)) {
            is ParsedEscape.Literal -> addLiteral(sequence, escape.codePoint, start)
            is ParsedEscape.Quote -> addQuote(sequence, escape.codePoints, start)
            is ParsedEscape.Assertion -> addAssertion(sequence, escape.kind, start)
            is ParsedEscape.CharSet -> {
                cursor.chargeNode()
                addCharSet(sequence, escape.sets, start)
            }
        }
    }

    /** Adds the text of `\Q...\E`. A quantifier behind it applies to its last character only. */
    private fun addQuote(sequence: SequenceBuilder, codePoints: IntArray, start: Int) {
        for (i in 0 until codePoints.size - 1) {
            cursor.chargeNode()
            sequence.addLiteral(codePoints[i], literalAtom(codePoints[i], start))
        }
        if (codePoints.isNotEmpty()) {
            addLiteral(sequence, codePoints.last(), start)
        }
    }

    private fun addLiteral(sequence: SequenceBuilder, codePoint: Int, start: Int) {
        cursor.chargeNode()
        val atom = literalAtom(codePoint, start)
        val quantifier = parseQuantifier()
        if (quantifier == null) {
            sequence.addLiteral(codePoint, atom)
        } else {
            sequence.addQuantifiedLiteral(codePoint, repeat(atom, quantifier))
        }
    }

    private fun literalAtom(codePoint: Int, start: Int): RegexAst.CharAtom {
        if (CodePointRangeSet.isSurrogate(codePoint)) {
            return RegexAst.CharAtom.EMPTY_LANGUAGE
        }
        val set = cursor.charSets.literal(codePoint)
        return RegexAst.CharAtom(semantic = set, emission = set, startIndex = start)
    }

    private fun addCharSet(sequence: SequenceBuilder, sets: AtomSets, start: Int, isDot: Boolean = false) {
        addAtom(sequence, RegexAst.CharAtom(sets.semantic, sets.emission, start, isDot))
    }

    /** Adds [atom] with the quantifier behind it, if there is one. */
    private fun addAtom(sequence: SequenceBuilder, atom: RegexAst) {
        val quantifier = parseQuantifier()
        sequence.add(if (quantifier == null) atom else repeat(atom, quantifier))
    }

    private fun parseQuantifier(): Quantifier? {
        cursor.skipTrivia()
        return QuantifierParser.tryParse(cursor)
    }

    private fun repeat(atom: RegexAst, quantifier: Quantifier): RegexAst {
        cursor.chargeNode()
        return RegexAst.Repeat(atom, quantifier.min, quantifier.max, quantifier.startIndex)
    }

    private fun addAssertion(sequence: SequenceBuilder, kind: AssertionKind, start: Int) {
        cursor.chargeNode()
        addZeroWidth(sequence, RegexAst.Assertion(kind, cursor.activeFlags, start))
    }

    /** Adds an assertion or a lookaround. ECMA-262 does not allow a quantifier behind it, and Java does. */
    private fun addZeroWidth(sequence: SequenceBuilder, node: RegexAst) {
        sequence.add(node)
        cursor.skipTrivia()
        if (QuantifierParser.isAtQuantifier(cursor)) {
            if (!cursor.isJava) {
                cursor.syntaxError(cursor.pos, "Quantifier cannot follow zero-width assertion")
            }
            cursor.recordUnsupported(cursor.pos, "quantified zero-width assertion")
            QuantifierParser.tryParse(cursor)
        }
    }

    companion object {
        /** Set objects and array headers of one character class. Its ranges are charged to the range budget. */
        private const val CLASS_SET_BYTES: Long = 48L

        fun parse(ctx: CompileContext): ParsedPattern = RegexParser(ParserCursor(ctx)).parsePattern()
    }
}
