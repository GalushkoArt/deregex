package art.galushko.deregex.matching

import art.galushko.deregex.Cardinality
import art.galushko.deregex.Deregex
import art.galushko.deregex.testsupport.ECMA_FULL
import art.galushko.deregex.testsupport.JdkComparison
import art.galushko.deregex.testsupport.PatternOracle
import art.galushko.deregex.testsupport.assertGenerates
import art.galushko.deregex.testsupport.assertMatchesNothing
import art.galushko.deregex.testsupport.assertSyntaxError
import art.galushko.deregex.testsupport.assertUnsupported
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigInteger

class QuantifierTest {
    @Test
    fun boundsLimitTheNumberOfRepeats() {
        assertGenerates("a?", "", "a")
        assertGenerates("a{2}", "aa")
        assertGenerates("a{1,3}", "a", "aa", "aaa")
        assertGenerates("a{0}b", "b")
        assertGenerates("(?:ab){1,2}", "ab", "abab")
    }

    @Test
    fun openRepeatsEndAtTheOutputLimit() {
        val options = ECMA_FULL.toBuilder().maxOutputLength(3).build()

        assertGenerates("a*", "", "a", "aa", "aaa", options = options)
        assertGenerates("a+", "a", "aa", "aaa", options = options)
        assertGenerates("a{2,}", "aa", "aaa", options = options)
    }

    @ParameterizedTest
    @CsvSource("a??,a?", "a*?,a*", "'a+?b{2,4}?','a+b{2,4}'", "'(?:a|b){0,2}?','(?:a|b){0,2}'")
    fun reluctantQuantifierMatchesTheSameStrings(reluctant: String, greedy: String) {
        val length = 0..6
        val values = { pattern: String -> Deregex.compile(pattern).withLength(length.first, length.last).values().toList() }

        assertThat(values(reluctant)).isNotEmpty().isEqualTo(values(greedy))
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "(?:a?){2}", "(?:a?b?){2}", "(?:a?b?){1,3}", "(?:a?|bb){2,3}", "(?:(?:a?){2}b?){2}", "(?:(?:c{0}){3}a?){3}", "(?:|ab){0,2}b?",
            "((ab){1,1}(?:a|bb){1,1}){1,1}", "((a|b){1,1}|(ab|ba){1,1}){1,1}",
            "^(?:a|b){2}$", "^(?:a|b){1,3}$", "^(?:a|b){0}$", "^(?:a|b)+$", "^(?:a|b)*$",
        ],
    )
    fun repeatMatchesWhatTheJdkMatches(pattern: String) {
        JdkComparison.assertSameStrings(pattern, alphabet = "ab", maxLength = 5)
    }

    @Test
    fun repeatOfAnEmptyMatchAddsNothing() {
        assertThat(Deregex.compile("(){1,131072}").values().toList()).containsExactly("")
        assertThat(Deregex.compile("^(?:a?){1,131072}$").withLength(0, 3).values().toList()).containsExactly("", "a", "aa", "aaa")
    }

    /**
     * The JDK leaves such a loop after an iteration that consumed nothing, so what it matches depends on the position
     * and on the iteration count.
     */
    @ParameterizedTest
    @CsvSource(
        "(?:^|a){2},7", "(?s)(?:^|.){2},11", "'(?:^|a){2,3}',7", "'(?:^|a){2,}',7", "'(?:^|a){2,}?',7", "(?:\\b|x){2},8",
        "(?:(?=a)|b){2},11", "(?:^|a)*,7", "(?:^|a)+,7", "'(?:^|a){0,2}',7", "'(?:^|a){1,2}',7", "(?:^a?){2},7", "(^)+,3", "a(?:^)*,6",
    )
    fun javaRepeatThatCanMatchAnAssertionAloneIsUnsupported(pattern: String, index: Int) {
        assertUnsupported(pattern, index, "Java zero-width conditional repetition")
    }

    @ParameterizedTest
    @ValueSource(strings = ["(?:^|a)?", "(?:^|a){0,1}", "(?:^|a){1}"])
    fun javaRepeatOfAtMostOneIterationMayMatchAnAssertionAlone(pattern: String) {
        assertGenerates(pattern, "", "a")
    }

    @Test
    fun ecmaRepeatMayMatchAnAssertionAlone() {
        val options = ECMA_FULL.toBuilder().maxOutputLength(3).build()

        assertGenerates("(?:^|a){2}", "", "a", "aa", options = options)
        assertGenerates("(?:^|a){2,3}", "", "a", "aa", "aaa", options = options)
        assertGenerates("(?:^|a){2,}", "", "a", "aa", "aaa", options = options)
        assertGenerates("(?:^|a){2,}?", "", "a", "aa", "aaa", options = options)
        assertGenerates("(?:\\b|x){2}", "x", "xx", options = options)
    }

    /** ECMA has no upper limit for a bound, while the JDK stops at the largest `int`. */
    @Test
    fun hugeBoundsAreValidInEcmaOnly() {
        val upToTheOutputLimit = Cardinality.Exact(BigInteger.valueOf(10_001L))

        assertThat(Deregex.compile("^a{0,99999999999}$", ECMA_FULL).cardinality()).isEqualTo(upToTheOutputLimit)
        assertThat(Deregex.compile("^a{0,99999999999}$", ECMA_FULL).generateNonMatching()).isEqualTo("b")
        assertThat(Deregex.compile("^(?:a?){0,99999999999}$", ECMA_FULL).cardinality()).isEqualTo(upToTheOutputLimit)
        assertMatchesNothing("^a{99999999999}$", ECMA_FULL)
        assertSyntaxError("^a{99999999999,99999999998}$", 2, "Reversed quantifier bounds {99999999999,99999999998}", ECMA_FULL)

        assertThat(Deregex.compile("^a{0,2147483647}$").cardinality()).isEqualTo(upToTheOutputLimit)
        assertSyntaxError("a{0,2147483648}", 1, "Quantifier bound exceeds Int.MAX_VALUE")
        assertSyntaxError("a{0,99999999999}", 1, "Quantifier bound exceeds Int.MAX_VALUE")
    }

    @Test
    fun ecmaBraceThatIsNoQuantifierIsALiteral() {
        assertGenerates("a{b", "a{b", options = ECMA_FULL)
        assertGenerates("a{,3}", "a{,3}", options = ECMA_FULL)
        assertGenerates("a}", "a}", options = ECMA_FULL)
        assertGenerates("a}", "a}")
    }

    @Test
    fun quantifierAppliesToTheLastCharacterOfAQuote() {
        val shortest = Deregex.compile("\\Qab\\E*").withLength(1, 3).values().toList()

        assertThat(shortest).containsExactly("a", "ab", "abb")
        shortest.forEach { value -> PatternOracle.assertMatches("\\Qab\\E*", value) }
    }
}
