package art.galushko.deregex.matching

import art.galushko.deregex.Deregex
import art.galushko.deregex.MatchMode
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.testsupport.NodeEcmaFixtures
import art.galushko.deregex.testsupport.NodeResult
import art.galushko.deregex.testsupport.escaped
import art.galushko.deregex.testsupport.over
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

/** Compares the ECMA dialect with recorded results of Node.js. */
class NodeOracleTest {
    @ParameterizedTest
    @MethodSource("recordedResults")
    fun ecmaPatternGeneratesTheStringsThatNodeMatches(recorded: NodeResult) {
        for (matchMode in MatchMode.entries) {
            val options = RegexOptions.ecma262Builder().matchMode(matchMode).maxOutputLength(recorded.maxLength).build().over(recorded.alphabet)
            val generator = Deregex.compile(recorded.patternWithFlags, options)
            val characters = recorded.alphabet.codePoints().toArray().toSet()
            // A pattern may also name characters that are not in the alphabet.
            val generated = generator.values().filter { value -> value.codePoints().allMatch { codePoint -> codePoint in characters } }

            assertThat(generated.map(::escaped).toList())
                .describedAs("%s in %s mode", recorded, matchMode)
                .containsExactlyInAnyOrderElementsOf(recorded.matches(matchMode).map(::escaped))
            assertThat(generator.generateNonMatchingOrNull()).describedAs("non-matching value of %s", recorded).isNotIn(recorded.matches(matchMode))
        }
    }

    private companion object {
        @JvmStatic
        fun recordedResults(): List<NodeResult> = NodeEcmaFixtures.results
    }
}
