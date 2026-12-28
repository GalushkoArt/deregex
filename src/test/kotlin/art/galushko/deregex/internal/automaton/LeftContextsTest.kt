package art.galushko.deregex.internal.automaton

import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.RegexOptions
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class LeftContextsTest {
    @Test
    fun textsThatNoAssertionCanTellApartShareAContext() {
        val contexts = Contexts("\\b", domain = "ab-+")

        // The start of the input is like a character that belongs to no word.
        assertThat(contexts.after("-")).isEqualTo(LeftContexts.START)
        assertThat(contexts.after("a")).isNotEqualTo(LeftContexts.START)
        assertThat(contexts.after("-+ab")).isEqualTo(contexts.after("a"))
    }

    @Test
    fun theStartIsAContextOfItsOwnIfAnAssertionAsksForIt() {
        val contexts = Contexts("^", domain = "ab")

        assertThat(contexts.after("a")).isNotEqualTo(LeftContexts.START)
        assertThat(contexts.after("ab")).isEqualTo(contexts.after("a"))
    }

    @Test
    fun lookbehindsTellApartTheSetsThatTheyAskFor() {
        val contexts = Contexts("(?<=[ab])(?<![bc])", domain = "abcd")

        assertThat(listOf("a", "b", "c", "d").map(contexts::after)).doesNotHaveDuplicates()
        assertThat(contexts.after("d")).isEqualTo(LeftContexts.START)
    }

    @Test
    fun aLookaheadDoesNotAskForTheTextBeforeIt() {
        val contexts = Contexts("(?=a)", domain = "ab")

        assertThat(contexts.after("a")).isEqualTo(LeftContexts.START)
        assertThat(contexts.after("b")).isEqualTo(LeftContexts.START)
    }

    @Test
    fun aCombiningMarkKeepsWhatIsKnownAboutTheBaseBeforeIt() {
        val contexts = Contexts("\\b", domain = "a-\u0301")

        assertThat(contexts.after("a\u0301")).isEqualTo(contexts.after("a"))
        assertThat(contexts.after("-\u0301")).isEqualTo(LeftContexts.START)
        assertThat(contexts.after("a\u0301-")).isEqualTo(LeftContexts.START)
    }

    /** This ties [AssertionNeeds] to [AssertionTester]. A fact that only the tester knows about would show here. */
    @ParameterizedTest
    @ValueSource(
        strings = [
            "^", "$", "\\A", "\\Z", "\\z", "\\b", "\\B", "(?m)^", "(?m)$", "(?d)$", "(?md)^", "(?md)$", "(?U)\\b", "(?i)\\b",
            "(?<=[a\r])", "(?<![a\r])", "(?=[a\r])", "(?![a\r])",
        ],
    )
    fun anAssertionTreatsAllTextsOfAContextAlike(pattern: String) {
        val dialects = if ("\\A \\Z \\z".contains(pattern) || pattern.matches(Regex("\\(\\?[a-zA-Z]+\\).*"))) JAVA_ONLY else BOTH_DIALECTS
        for (options in dialects) {
            val small = SmallPattern(pattern, domain = CHARACTERS, options)
            val contexts = LeftContexts(small.ctx, small.needs, small.alphabet)
            val tester = AssertionTester(options.dialect)
            for (text in texts(maxLength = 3)) {
                val context = contexts[Contexts(small, contexts).after(text)]
                val exact = text.fold(LeftContext(AssertionTester.NO_CHARACTER, hasBase = false)) { left, character ->
                    LeftContext(character.code, AssertionTester.hasBaseAfter(character.code, left.hasBase))
                }
                for (next in CHARACTERS.map(Char::code) + AssertionTester.NO_CHARACTER) {
                    assertThat(tester.test(small.body, context, next))
                        .describedAs("%s after %s before %d", pattern, text.map(Char::code), next)
                        .isEqualTo(tester.test(small.body, exact, next))
                }
            }
        }
    }

    @Test
    fun theNumberOfContextsIsLimited() {
        val letters = (0 until 300).map { i -> Char(0x4E00 + i) }.joinToString("")

        assertThatThrownBy { Contexts(letters.map { letter -> "(?<=$letter)" }.joinToString(""), domain = letters) }
            .isInstanceOfSatisfying(RegexLimitExceededException::class.java) { e -> assertThat(e.limitName).isEqualTo("leftContexts") }
    }

    private fun texts(maxLength: Int): List<String> =
        generateSequence(listOf("")) { shorter -> shorter.flatMap { text -> CHARACTERS.map { character -> text + character } } }
            .take(maxLength + 1)
            .flatten()
            .toList()

    private class Contexts(private val small: SmallPattern, private val contexts: LeftContexts) {
        constructor(small: SmallPattern) : this(small, LeftContexts(small.ctx, small.needs, small.alphabet))

        constructor(pattern: String, domain: String) : this(SmallPattern(pattern, domain))

        fun after(text: String): Int = text.fold(LeftContexts.START) { id, character ->
            contexts.after(id, small.alphabet.minterms.indexOfFirst { minterm -> minterm.contains(character.code) })
        }
    }

    private companion object {
        /** A letter, another character, two line terminators that can form a pair, a third one, and a combining mark. */
        const val CHARACTERS: String = "a-\r\n\u0085\u0301"
        val JAVA_ONLY: List<RegexOptions> = listOf(RegexOptions.DEFAULT)
        val BOTH_DIALECTS: List<RegexOptions> = listOf(RegexOptions.DEFAULT, RegexOptions.ECMA_262)
    }
}
