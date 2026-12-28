package art.galushko.deregex

import art.galushko.deregex.testsupport.ECMA_FULL
import art.galushko.deregex.testsupport.compile
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.catchThrowableOfType
import org.junit.jupiter.api.Test

/** What a failure tells about the pattern. */
class RegexExceptionTest {
    @Test
    fun syntaxErrorTellsWhereAndWhy() {
        val failure = failureOf<RegexSyntaxException> { Deregex.compile("x(abc") }

        assertThat(failure.pattern).isEqualTo("x(abc")
        assertThat(failure.index).isEqualTo(1)
        assertThat(failure.detail).isEqualTo("Unclosed group")
        assertThat(failure).hasMessage("Invalid regex syntax at index 1 in 'x(abc': Unclosed group")
    }

    @Test
    fun unsupportedFeatureTellsWhereAndWhich() {
        val failure = failureOf<UnsupportedRegexFeatureException> { Deregex.compile("(a)\\1") }

        assertThat(failure.pattern).isEqualTo("(a)\\1")
        assertThat(failure.index).isEqualTo(3)
        assertThat(failure.feature).isEqualTo("backreference")
        assertThat(failure).hasMessage("Unsupported regex feature 'backreference' at index 3 in '(a)\\1'")
    }

    @Test
    fun exceededLimitTellsItsNameAndValue() {
        val failure = failureOf<RegexLimitExceededException> { compile("abcdef") { maxPatternLength(5) } }

        assertThat(failure.pattern).isEqualTo("abcdef")
        assertThat(failure.limitName).isEqualTo("patternLength")
        assertThat(failure.limit).isEqualTo(5L)
        assertThat(failure).hasMessage("Regex limit 'patternLength' (5) exceeded for 'abcdef'")
    }

    @Test
    fun unsatisfiablePatternTellsWhatIsMissing() {
        val noMatch = failureOf<UnsatisfiablePatternException> { Deregex.compile("[]", ECMA_FULL).generate() }
        val noNonMatch = failureOf<UnsatisfiablePatternException> { Deregex.compile("(?s).*").generateNonMatching() }

        assertThat(noMatch.pattern).isEqualTo("[]")
        assertThat(noMatch.detail).isEqualTo("no string with a length in 0..10000 and allowed characters matches")
        assertThat(noMatch).hasMessage("Cannot generate value for pattern '[]': no string with a length in 0..10000 and allowed characters matches")
        assertThat(noNonMatch.detail).isEqualTo("every string with a length in 0..10000 matches")
    }

    /** Callers can catch one type for all of them, and it is the one that wrong arguments have. */
    @Test
    fun allFailuresHaveACommonType() {
        val failures = listOf<() -> Any?>(
            { Deregex.compile("(") },
            { Deregex.compile("(a)\\1") },
            { compile("ab") { maxPatternLength(1) } },
            { Deregex.compile("[]", ECMA_FULL).generate() },
        )

        assertThat(failures).allSatisfy { action ->
            val failure = failureOf<RegexGenerationException> { action() }
            assertThat(failure).isInstanceOf(IllegalArgumentException::class.java)
            assertThat(failure.pattern).isNotEmpty()
        }
    }

    @Test
    fun messageShowsTheStartOfALongPattern() {
        val messageFor = { pattern: String -> failureOf<RegexLimitExceededException> { compile(pattern) { maxPatternLength(1) } }.message }

        assertThat(messageFor("a".repeat(80))).endsWith("exceeded for '${"a".repeat(80)}'")
        assertThat(messageFor("a".repeat(100))).endsWith("exceeded for '${"a".repeat(80)}...'")
        assertThat(failureOf<RegexSyntaxException> { Deregex.compile("a".repeat(100) + "(") }.pattern).hasSize(101)
    }

    /** Half of a surrogate pair at the end of the shown part would be an invalid character in a log. */
    @Test
    fun messageKeepsSurrogatePairsWhole() {
        val messageFor = { pattern: String -> failureOf<RegexLimitExceededException> { compile(pattern) { maxPatternLength(1) } }.message }

        assertThat(messageFor("a".repeat(79) + "\uD83D\uDE00b")).endsWith("exceeded for '${"a".repeat(79)}...'")
        assertThat(messageFor("a".repeat(78) + "\uD83D\uDE00b")).endsWith("exceeded for '${"a".repeat(78)}\uD83D\uDE00...'")
    }

    private inline fun <reified T : RegexGenerationException> failureOf(noinline action: () -> Any?): T =
        requireNotNull(catchThrowableOfType(T::class.java) { action() }) { "Expected ${T::class.simpleName}" }
}
