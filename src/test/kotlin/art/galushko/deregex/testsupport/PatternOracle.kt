package art.galushko.deregex.testsupport

import art.galushko.deregex.MatchMode
import org.assertj.core.api.Assertions.assertThat
import java.util.regex.Pattern

/** Asks `java.util.regex` whether one string matches a pattern. */
internal object PatternOracle {
    /** Longer inputs can overflow the stack of the backtracking matcher. */
    const val MAX_SAFE_ORACLE_LENGTH: Int = 512

    fun matches(pattern: String, input: String, matchMode: MatchMode = MatchMode.FULL): Boolean =
        matches(Pattern.compile(pattern), input, matchMode)

    fun matches(compiled: Pattern, input: String, matchMode: MatchMode): Boolean {
        require(input.length <= MAX_SAFE_ORACLE_LENGTH) {
            "Input length ${input.length} is above the limit of $MAX_SAFE_ORACLE_LENGTH for java.util.regex"
        }
        val matcher = compiled.matcher(input)
        return when (matchMode) {
            MatchMode.FULL -> matcher.matches()
            MatchMode.SUBSTRING -> matcher.find()
        }
    }

    fun assertMatches(pattern: String, input: String, matchMode: MatchMode = MatchMode.FULL) {
        assertThat(matches(pattern, input, matchMode))
            .withFailMessage("Expected %s to match %s in %s mode", escaped(input), escaped(pattern), matchMode)
            .isTrue()
    }

    fun assertDoesNotMatch(pattern: String, input: String, matchMode: MatchMode = MatchMode.FULL) {
        assertThat(matches(pattern, input, matchMode))
            .withFailMessage("Expected %s not to match %s in %s mode", escaped(input), escaped(pattern), matchMode)
            .isFalse()
    }
}
