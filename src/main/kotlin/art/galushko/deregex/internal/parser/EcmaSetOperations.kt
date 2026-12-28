package art.galushko.deregex.internal.parser

/**
 * Detects the set operations that the `v` flag of ECMA-262 adds to character classes, such as `[\w--\d]`,
 * `[\w&&[a-f]]`, and nested classes as their operands. They are unsupported.
 *
 * The library follows the rules of the `u` flag, where some of the same text is valid with another meaning. For
 * example `[a--]` holds a range there. Only text that is an error under the `u` flag, or that would silently match
 * something else than its author meant, counts as a set operation.
 */
internal class EcmaSetOperations(private val cursor: ParserCursor) {
    private val brackets: BracketIndex by lazy(LazyThreadSafetyMode.NONE) { BracketIndex.build(cursor) }

    /** Skips a set operator and its nested right operand if [members] is followed by one. */
    fun trySkip(members: CharClassBuilder): Boolean = when (cursor.peek()) {
        '[' -> trySkipNestedLeftOperand(members)
        '-' -> {
            val isOperator = !members.isOperandEmpty && isSubtraction(members)
            if (isOperator) {
                skipOperator(members, SUBTRACTION)
            }
            isOperator
        }
        '&' -> {
            val isOperator = !members.isOperandEmpty && isIntersectionWithClass()
            if (isOperator) {
                skipOperator(members, INTERSECTION)
            }
            isOperator
        }
        else -> false
    }

    private fun isSubtraction(members: CharClassBuilder): Boolean {
        if (!cursor.hasRemaining(OPERATOR_LENGTH + 1) || cursor.peek(1) != '-') {
            return false
        }
        val afterOperator = cursor.peek(OPERATOR_LENGTH)
        if (afterOperator == ']' || afterOperator == '-') {
            return false
        }
        // Under the u flag `x--` starts the range from `x` to `-`, which is valid unless it is reversed.
        val rangeStart = members.pendingLiteral
        val isInvalidRange = if (rangeStart != null) rangeStart > '-'.code else members.endsWithEscapedSet
        return isInvalidRange && isInsideClass(cursor.pos + OPERATOR_LENGTH)
    }

    private fun isIntersectionWithClass(): Boolean =
        cursor.pattern.startsWith("&&[", cursor.pos) && isInsideClass(cursor.pos + OPERATOR_LENGTH)

    private fun trySkipNestedLeftOperand(members: CharClassBuilder): Boolean {
        val operator = (findClassEnd(cursor.pos) ?: return false) + 1
        val pattern = cursor.pattern
        val operand = operator + OPERATOR_LENGTH
        if (operand >= pattern.length || pattern[operand] == ']') {
            return false
        }
        val feature = when {
            pattern.startsWith("--", operator) && pattern[operand] != '-' -> SUBTRACTION
            pattern.startsWith("&&", operator) -> INTERSECTION
            else -> return false
        }
        if (!isInsideClass(operand)) {
            return false
        }
        cursor.pos = operator
        skipOperator(members, feature)
        return true
    }

    private fun skipOperator(members: CharClassBuilder, feature: String) {
        cursor.recordUnsupported(cursor.pos, feature)
        members.addUnknownItem()
        cursor.pos += OPERATOR_LENGTH
        if (!cursor.isEof() && cursor.peek() == '[') {
            val end = findClassEnd(cursor.pos) ?: cursor.syntaxError(cursor.pos, "Unclosed character class")
            cursor.pos = end + 1
        }
    }

    /** Index of the bracket that closes the class which opens at [open]. */
    private fun findClassEnd(open: Int): Int? {
        cursor.workBudget.charge(1L)
        return brackets.findEnclosingClose(open + 1)
    }

    /** Whether a closing bracket ends the class around [position]. */
    private fun isInsideClass(position: Int): Boolean {
        cursor.workBudget.charge(1L)
        return brackets.findEnclosingClose(position) != null
    }

    /**
     * For each position behind [offset], the closing bracket that belongs to the innermost bracket open there. It is
     * computed once for the whole pattern, so that many unclosed brackets do not lead to quadratic time.
     */
    private class BracketIndex private constructor(
        private val offset: Int,
        private val levelAt: IntArray,
        private val closeOfLevel: IntArray,
    ) {
        fun findEnclosingClose(position: Int): Int? =
            levelAt.getOrNull(position - offset)?.let { level -> closeOfLevel[level] }?.takeIf { close -> close >= 0 }

        companion object {
            /** Starts at the position of [cursor], which is inside a class. */
            fun build(cursor: ParserCursor): BracketIndex {
                val pattern = cursor.pattern
                val offset = cursor.pos
                cursor.workBudget.charge((pattern.length - offset).toLong())
                val levelAt = IntArray(pattern.length - offset)
                // Every bracket may start a new level, and so does the text before the first one.
                val closeOfLevel = IntArray(levelAt.size + 1) { -1 }
                val open = IntArray(levelAt.size)
                var openCount = 0
                var outerLevel = 0
                var nextLevel = 1
                var position = offset
                while (position < pattern.length) {
                    levelAt[position - offset] = if (openCount > 0) open[openCount - 1] else outerLevel
                    when (pattern[position]) {
                        '\\' -> position++
                        '[' -> open[openCount++] = nextLevel++
                        ']' -> if (openCount > 0) {
                            closeOfLevel[open[--openCount]] = position
                        } else {
                            closeOfLevel[outerLevel] = position
                            outerLevel = nextLevel++
                        }
                    }
                    position++
                }
                return BracketIndex(offset, levelAt, closeOfLevel)
            }
        }
    }

    private companion object {
        private const val OPERATOR_LENGTH: Int = 2
        private const val SUBTRACTION: String = "ECMA-262 v-flag character class set subtraction '--'"
        private const val INTERSECTION: String = "ECMA-262 v-flag character class set intersection '&&'"
    }
}
