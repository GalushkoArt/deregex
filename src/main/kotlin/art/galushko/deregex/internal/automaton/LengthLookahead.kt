package art.galushko.deregex.internal.automaton

import art.galushko.deregex.RegexDialect
import art.galushko.deregex.internal.charset.BuiltInCharClasses
import art.galushko.deregex.internal.charset.CodePointRangeSet
import art.galushko.deregex.internal.normalizer.PinnedLookaround
import art.galushko.deregex.internal.parser.AssertionKind
import art.galushko.deregex.internal.parser.RegexAst

/**
 * A lookahead such as `(?=[a-z]{8,20}$)`, which asks for an input of one kind of character and a certain length. Most
 * patterns with such a condition can do without an automaton for it.
 */
internal class LengthLookahead private constructor(
    val characters: CodePointRangeSet,
    /** How many [characters] there have to be. */
    val count: IntRange,
    /** Line terminators that `$` allows behind the [characters]. The count says nothing about inputs that end in one. */
    val finalTerminators: CodePointRangeSet,
) {
    companion object {
        /** Returns `null` if [lookaround] has another form. */
        fun of(lookaround: PinnedLookaround, dialect: RegexDialect): LengthLookahead? {
            if (!lookaround.positive || !lookaround.lookahead) {
                return null
            }
            val body = lookaround.body
            val items = (if (body is RegexAst.Sequence) body.items else listOf(body))
                .dropWhile { item -> item is RegexAst.Assertion && item.isInputStart }
            val ends = items.drop(1).filterIsInstance<RegexAst.Assertion>().filter { assertion -> assertion.isInputEnd }
            if (ends.isEmpty() || ends.size != items.size - 1) {
                return null
            }
            val repeat = items.first() as? RegexAst.Repeat ?: RegexAst.Repeat(items.first(), min = 1, max = 1)
            val atom = repeat.body as? RegexAst.CharAtom ?: return null
            return LengthLookahead(atom.semantic, repeat.min..(repeat.max ?: Int.MAX_VALUE), finalTerminators(ends, dialect))
        }

        private fun finalTerminators(ends: List<RegexAst.Assertion>, dialect: RegexDialect): CodePointRangeSet =
            ends.filter { end -> end.kind != AssertionKind.INPUT_END && AssertionTester.rulesFor(end, dialect) == RegexDialect.JAVA }
                .fold(CodePointRangeSet.EMPTY) { set, end -> set.union(BuiltInCharClasses.lineTerms(RegexDialect.JAVA, end.flags)) }
    }
}
