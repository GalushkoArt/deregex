package art.galushko.deregex.internal.automaton

import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.RegexOptions
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class AssertionCompilerTest {
    @Test
    fun itBuildsTheSameLanguageAsGlushkovConstructionWithoutAssertions() {
        for (pattern in listOf("a{1,3}", "a{2,}", "(?:ab)*", "(?:a|b){0,2}", "(?:a?b?){2}", "a|bb", "", "a{0}")) {
            val small = SmallPattern(pattern, domain = "ab")

            assertThat(small.language(small.compileWithAssertions(), maxLength = 4))
                .describedAs(pattern)
                .isEqualTo(small.language(small.compileWithGlushkov(), maxLength = 4))
        }
    }

    @Nested
    inner class LineAssertions {
        @Test
        fun inJavaADollarAllowsOneFinalLineTerminator() {
            assertThat(matches("a$[\r\n]*", "a\r\n")).containsExactly("a", "a\r", "a\n", "a\r\n")
            assertThat(matches("a\\Z[\r\n]*", "a\r\n")).containsExactly("a", "a\r", "a\n", "a\r\n")
        }

        @Test
        fun withTheFlagForUnixLinesOnlyALineFeedIsATerminator() {
            assertThat(matches("(?d)a$[\r\n]*", "a\r\n")).containsExactly("a", "a\n")
        }

        @Test
        fun nothingFollowsTheEndOfTheInput() {
            assertThat(matches("a\\z[\r\n]*", "a\r\n")).containsExactly("a")
            assertThat(matches("a$[\r\n]*", "a\r\n", RegexOptions.ECMA_262)).containsExactly("a")
        }

        @Test
        fun nothingComesBeforeTheStartOfTheInput() {
            assertThat(matches("[ab]*^a", "ab")).containsExactly("a")
            assertThat(matches("[ab]*\\Aa", "ab")).containsExactly("a")
        }

        @Test
        fun withMultilineModeALineStartsAfterATerminator() {
            assertThat(matches("(?m)a[\r\n]^a", "a\r\n")).containsExactly("a\ra", "a\na")
            assertThat(matches("(?md)a[\r\n]^a", "a\r\n")).containsExactly("a\na")
        }

        @Test
        fun inJavaNoLineStartsOrEndsBetweenACarriageReturnAndALineFeed() {
            assertThat(matches("(?m)a\r^\na", "a\r\n")).isEmpty()
            assertThat(matches("(?m)a\r$\na", "a\r\n")).isEmpty()
            assertThat(matches("(?m)a\r^\ra", "a\r\n")).containsExactly("a\r\ra")
        }

        @Test
        fun inJavaNoLineStartsAtTheEndOfTheInput() {
            assertThat(matches("(?m)a\n^b?", "ab\n")).containsExactly("a\nb")
        }

        @Test
        fun withMultilineModeALineEndsBeforeATerminator() {
            assertThat(matches("(?m)a$[ab\n]?", "ab\n")).containsExactly("a", "a\n")
        }
    }

    @Nested
    inner class WordBoundaries {
        @Test
        fun aWordBoundaryLiesBetweenAWordCharacterAndAnotherOne() {
            assertThat(matches("[a-]\\b[a-]", "a-")).containsExactly("a-", "-a")
            assertThat(matches("[a-]\\B[a-]", "a-")).containsExactly("aa", "--")
            assertThat(matches("\\b[a-]\\b", "a-")).containsExactly("a")
        }

        @Test
        fun inJavaACombiningMarkBelongsToTheWordOfTheLetterBeforeIt() {
            assertThat(matches("[a-]$ACUTE\\b-", "a-$ACUTE")).containsExactly("a$ACUTE-")
            assertThat(matches("[a-]\\b$ACUTE", "a-$ACUTE")).isEmpty()
        }
    }

    @Nested
    inner class Lookarounds {
        @Test
        fun aLookaheadRestrictsTheNextCharacter() {
            assertThat(matches("(?=a)[ab]b?", "ab")).containsExactly("a", "ab")
            assertThat(matches("(?!a)[ab]b?", "ab")).containsExactly("b", "bb")
            assertThat(matches("a(?!b)[ab]?", "ab")).containsExactly("a", "aa")
        }

        @Test
        fun aLookbehindRestrictsThePreviousCharacter() {
            assertThat(matches("[ab](?<=a)b?", "ab")).containsExactly("a", "ab")
            assertThat(matches("[ab](?<!a)b?", "ab")).containsExactly("b", "bb")
            assertThat(matches("(?<!a)b", "ab")).containsExactly("b")
            assertThat(matches("(?<=a)b", "ab")).isEmpty()
        }

        @Test
        fun conditionsAddUp() {
            assertThat(matches("[ab]?(?<=a)(?!b)[ab]?", "ab")).containsExactly("a", "aa")
        }
    }

    @Nested
    inner class SurroundedByText {
        @Test
        fun aMatchCanLieAnywhereInTheText() {
            assertThat(matches("b\\b", "b-", surrounded = true, maxLength = 2)).containsExactly("b", "bb", "b-", "-b")
            assertThat(matches("^b", "ab", surrounded = true, maxLength = 2)).containsExactly("b", "ba", "bb")
        }

        @Test
        fun anEmptyMatchCanLieInsideASurrogatePair() {
            val small = SmallPattern("(?<!$EMOJI)(?!$EMOJI)", domain = EMOJI)

            assertThat(matchesInText(small, hasMatchesInsidePairs = false)).containsExactly("")
            assertThat(matchesInText(small, hasMatchesInsidePairs = true)).containsExactly("", EMOJI, EMOJI + EMOJI)
        }

        @Test
        fun onlyTheDotOfJavaReadsOneHalfOfASurrogatePair() {
            val pattern = "(?<!$EMOJI)(?!$EMOJI)."

            assertThat(matchesInText(SmallPattern(pattern, domain = EMOJI), hasMatchesInsidePairs = true))
                .containsExactly(EMOJI, EMOJI + EMOJI)
            assertThat(matchesInText(SmallPattern(pattern, domain = EMOJI), hasMatchesInsidePairs = false)).isEmpty()
            assertThat(matchesInText(SmallPattern(pattern, domain = EMOJI, RegexOptions.ECMA_262), hasMatchesInsidePairs = true)).isEmpty()
        }

        private fun matchesInText(small: SmallPattern, hasMatchesInsidePairs: Boolean): List<String> =
            small.language(small.compileWithAssertions(SurroundingText(small.domainSet, hasMatchesInsidePairs)), maxLength = 2)
    }

    @Test
    fun theNumberOfNodesIsLimited() {
        val small = SmallPattern("\\ba{40000}", domain = "a")

        assertThatThrownBy { small.compileWithAssertions() }
            .isInstanceOfSatisfying(RegexLimitExceededException::class.java) { e -> assertThat(e.limitName).isEqualTo("nfaStates") }
    }

    @Test
    fun allMemoryIsReturnedWhenTheAutomatonIsBuilt() {
        val small = SmallPattern("(?:\\bab?-){1,30}", domain = "ab-")
        val usedByTree = small.ctx.automatonBudget.usedBytes

        small.compileWithAssertions()

        assertThat(small.ctx.automatonBudget.usedBytes).isEqualTo(usedByTree)
    }

    private fun matches(
        pattern: String,
        domain: String,
        options: RegexOptions = RegexOptions.DEFAULT,
        surrounded: Boolean = false,
        maxLength: Int = 4,
    ): List<String> {
        val small = SmallPattern(pattern, domain, options)
        val text = if (surrounded) SurroundingText(small.domainSet, hasMatchesInsidePairs = false) else null
        return small.language(small.compileWithAssertions(text), maxLength)
    }

    private companion object {
        /** Combining acute accent. */
        const val ACUTE: String = "\u0301"
        const val EMOJI: String = "\uD83D\uDE00"
    }
}
