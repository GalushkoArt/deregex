package art.galushko.deregex.internal.automaton

import art.galushko.deregex.RegexDialect
import art.galushko.deregex.internal.charset.BuiltInCharClasses
import art.galushko.deregex.internal.charset.CodePointRangeSet
import art.galushko.deregex.internal.charset.RegexFlags
import art.galushko.deregex.internal.parser.AssertionKind
import art.galushko.deregex.internal.parser.RegexAst

/** The end of the text before a position. */
internal class LeftContext(
    /** The character before the position, or [AssertionTester.NO_CHARACTER] at the start of the input. */
    val previous: Int,
    /**
     * Whether the text ends in a letter or digit that may have combining marks behind it. This is only known where it
     * matters, see [LeftContexts].
     */
    val hasBase: Boolean,
)

/**
 * Decides whether assertions and lookarounds of a single character hold at a position. It looks at the text before the
 * position and at the next character, which is [NO_CHARACTER] at the end of the input.
 *
 * [AssertionNeeds] lists what is asked here about the text before a position, and has to change together with it.
 */
internal class AssertionTester(private val dialect: RegexDialect) {
    /** What may follow if [node] holds between [left] and [next], or `null` if it does not hold. */
    fun test(node: RegexAst, left: LeftContext, next: Int): RestOfInput? = when (node) {
        is RegexAst.Assertion -> testAssertion(node, left, next)
        is RegexAst.Lookaround -> {
            val codePoint = if (node.lookahead) next else left.previous
            anythingIf(singleCharOf(node).semantic.contains(codePoint) == node.positive)
        }
        else -> error("Not an assertion: $node")
    }

    private fun testAssertion(assertion: RegexAst.Assertion, left: LeftContext, next: Int): RestOfInput? = when (assertion.kind) {
        AssertionKind.INPUT_START -> anythingIf(isStart(left))
        AssertionKind.INPUT_END -> RestOfInput.NOTHING
        AssertionKind.INPUT_END_OR_FINAL_TERMINATOR -> testJavaInputEnd(assertion.flags, left, next)
        AssertionKind.CARET -> anythingIf(if (assertion.isInputStart) isStart(left) else isLineStart(assertion.flags, left, next))
        AssertionKind.DOLLAR -> when {
            !assertion.isInputEnd -> anythingIf(isLineEnd(assertion.flags, left, next))
            dialect == RegexDialect.ECMA_262 -> RestOfInput.NOTHING
            else -> testJavaInputEnd(assertion.flags, left, next)
        }
        AssertionKind.WORD_BOUNDARY -> anythingIf(isWordBoundary(assertion.flags, left, next))
        AssertionKind.NON_WORD_BOUNDARY -> anythingIf(!isWordBoundary(assertion.flags, left, next))
    }

    private fun anythingIf(holds: Boolean): RestOfInput? = if (holds) RestOfInput.ANYTHING else null

    private fun isStart(left: LeftContext): Boolean = left.previous == NO_CHARACTER

    private fun testJavaInputEnd(flags: RegexFlags, left: LeftContext, next: Int): RestOfInput? = when {
        flags.hasUnixLines -> RestOfInput.FINAL_LINE_FEED
        isInsideCrLf(left, next) -> null
        else -> RestOfInput.FINAL_LINE_TERMINATOR
    }

    /** In Java, unlike ECMA-262, no line starts at the end of the input. */
    private fun isLineStart(flags: RegexFlags, left: LeftContext, next: Int): Boolean {
        val lineTerms = BuiltInCharClasses.lineTerms(dialect, flags)
        val isAfterLine = isStart(left) || lineTerms.contains(left.previous)
        return isAfterLine && (dialect == RegexDialect.ECMA_262 || (next != NO_CHARACTER && !isInsideCrLf(left, next)))
    }

    private fun isLineEnd(flags: RegexFlags, left: LeftContext, next: Int): Boolean {
        val lineTerms = BuiltInCharClasses.lineTerms(dialect, flags)
        val pairIsOneTerminator = lineTerms === BuiltInCharClasses.JAVA_LINE_TERMS
        return next == NO_CHARACTER || (lineTerms.contains(next) && !(pairIsOneTerminator && isInsideCrLf(left, next)))
    }

    private fun isInsideCrLf(left: LeftContext, next: Int): Boolean = left.previous == '\r'.code && next == '\n'.code

    private fun isWordBoundary(flags: RegexFlags, left: LeftContext, next: Int): Boolean {
        if (countsMarks(dialect, flags)) {
            val isWordAfter = if (BuiltInCharClasses.ALL_MN.contains(next)) left.hasBase else BuiltInCharClasses.ASCII_WORD.contains(next)
            return isJavaWordBefore(left) != isWordAfter
        }
        val word = BuiltInCharClasses.wordSet(dialect, flags)
        return word.contains(left.previous) != word.contains(next)
    }

    companion object {
        /** Is in no set of code points. */
        const val NO_CHARACTER: Int = -1

        /** The set of a lookaround inside of a pattern. Normalization has turned its body into a single atom. */
        fun singleCharOf(lookaround: RegexAst.Lookaround): RegexAst.CharAtom = lookaround.body as RegexAst.CharAtom

        /** The dialect that decides what [assertion] means. ECMA-262 has no `\Z`, so the library reads it as Java does. */
        fun rulesFor(assertion: RegexAst.Assertion, dialect: RegexDialect): RegexDialect =
            if (assertion.kind == AssertionKind.INPUT_END_OR_FINAL_TERMINATOR) RegexDialect.JAVA else dialect

        /**
         * Whether `\b` treats a combining mark behind a letter or digit as a word character, as `java.util.regex` does
         * without the flag `UNICODE_CHARACTER_CLASS`.
         */
        fun countsMarks(dialect: RegexDialect, flags: RegexFlags): Boolean =
            dialect == RegexDialect.JAVA && !flags.hasUnicodeClasses

        fun isJavaWordBefore(left: LeftContext): Boolean =
            BuiltInCharClasses.ASCII_WORD.contains(left.previous) || (left.hasBase && BuiltInCharClasses.BMP_MN.contains(left.previous))

        /**
         * Whether the text that ends with [codePoint] has a base in the sense of [LeftContext.hasBase]. Java looks for it
         * by `char`, so characters above U+FFFF are neither a base nor a mark here.
         */
        fun hasBaseAfter(codePoint: Int, hadBase: Boolean): Boolean =
            if (BuiltInCharClasses.BMP_MN.contains(codePoint)) hadBase else BuiltInCharClasses.BMP_LETTER_OR_DIGIT.contains(codePoint)

        /** The sets that decide about word boundaries where [countsMarks] holds. */
        val JAVA_WORD_SETS: List<CodePointRangeSet> by lazy {
            listOf(
                BuiltInCharClasses.ASCII_WORD,
                BuiltInCharClasses.BMP_MN,
                BuiltInCharClasses.ALL_MN,
                BuiltInCharClasses.BMP_LETTER_OR_DIGIT,
            )
        }
    }
}
