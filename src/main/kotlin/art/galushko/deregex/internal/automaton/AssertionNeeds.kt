package art.galushko.deregex.internal.automaton

import art.galushko.deregex.RegexDialect
import art.galushko.deregex.internal.charset.BuiltInCharClasses
import art.galushko.deregex.internal.charset.CodePointRangeSet
import art.galushko.deregex.internal.charset.RegexFlags
import art.galushko.deregex.internal.parser.AssertionKind
import art.galushko.deregex.internal.parser.RegexAst
import art.galushko.deregex.internal.parser.nodes

/**
 * What the assertions and single-character lookarounds of a pattern ask about the characters around them.
 * [AssertionTester] is what asks.
 */
internal class AssertionNeeds private constructor(private val dialect: RegexDialect) {
    private val before = LinkedHashSet<CodePointRangeSet>()
    private val unsplit = LinkedHashSet<CodePointRangeSet>()

    /** Whether the pattern has any assertion or lookaround. */
    var hasAssertions: Boolean = false
        private set

    /** Whether it matters that a position is at the start of the input. */
    var start: Boolean = false
        private set

    /** Whether the words of [AssertionTester.isJavaWordBefore] matter. */
    var javaWords: Boolean = false
        private set

    /** Sets of which it matters whether they contain the character before a position. */
    val setsBefore: Set<CodePointRangeSet>
        get() = before

    /** Sets that the minterms of the alphabet must not straddle. */
    val predicates: Set<CodePointRangeSet>
        get() = unsplit

    private fun add(node: RegexAst) {
        when (node) {
            is RegexAst.Assertion -> addAssertion(node)
            is RegexAst.Lookaround -> {
                val set = AssertionTester.singleCharOf(node).semantic
                unsplit.add(set)
                if (!node.lookahead) {
                    before.add(set)
                }
            }
            else -> return
        }
        hasAssertions = true
    }

    private fun addAssertion(assertion: RegexAst.Assertion) {
        when {
            assertion.isInputStart -> start = true
            assertion.kind == AssertionKind.WORD_BOUNDARY || assertion.kind == AssertionKind.NON_WORD_BOUNDARY -> addWordBoundary(assertion.flags)
            else -> addLineAssertion(assertion)
        }
    }

    private fun addWordBoundary(flags: RegexFlags) {
        if (AssertionTester.countsMarks(dialect, flags)) {
            javaWords = true
            unsplit.addAll(AssertionTester.JAVA_WORD_SETS)
        } else {
            val word = BuiltInCharClasses.wordSet(dialect, flags)
            before.add(word)
            unsplit.add(word)
        }
    }

    private fun addLineAssertion(assertion: RegexAst.Assertion) {
        val rules = AssertionTester.rulesFor(assertion, dialect)
        if (assertion.kind == AssertionKind.INPUT_END || (assertion.isInputEnd && rules == RegexDialect.ECMA_262)) {
            // Holds behind the last character, whichever it is.
            return
        }
        val lineTerms = BuiltInCharClasses.lineTerms(rules, assertion.flags)
        if (assertion.kind == AssertionKind.CARET) {
            start = true
            before.add(lineTerms)
        }
        if (lineTerms === BuiltInCharClasses.JAVA_LINE_TERMS) {
            before.add(CARRIAGE_RETURN)
            unsplit.addAll(JAVA_LINE_SETS)
        } else {
            unsplit.add(lineTerms)
        }
    }

    companion object {
        private val CARRIAGE_RETURN: CodePointRangeSet = CodePointRangeSet.ofSingle('\r'.code)
        private val JAVA_LINE_SETS: List<CodePointRangeSet> =
            listOf(BuiltInCharClasses.UNIX_LINE_TERMS, CARRIAGE_RETURN, BuiltInCharClasses.JAVA_LINE_TERMS)

        fun of(root: RegexAst, dialect: RegexDialect): AssertionNeeds {
            val needs = AssertionNeeds(dialect)
            root.nodes { node -> node !is RegexAst.Lookaround }.forEach(needs::add)
            return needs
        }
    }
}
