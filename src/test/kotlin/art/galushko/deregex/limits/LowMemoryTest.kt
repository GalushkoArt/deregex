package art.galushko.deregex.limits

import art.galushko.deregex.testsupport.ChildJvm
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

/** The largest patterns either work or fail with a limit in a new JVM with little memory. */
class LowMemoryTest {
    @ParameterizedTest(name = "{0}")
    @MethodSource("groups")
    fun largePatternsFitOrFailWithALimit(group: String) {
        val results = ChildJvm.runWithEach(ChildJvm.SMALL_HEAPS, LowMemoryProbe::class.java, group)

        val expected = expectedOutput(LowMemoryCases.GROUPS.getValue(group))
        assertThat(results).isEqualTo(ChildJvm.SMALL_HEAPS.associateWith { expected })
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("deepestPatterns")
    fun deepestAllowedNestingFitsASmallStack(group: String) {
        val results = ChildJvm.runWithEach(ChildJvm.SMALL_STACKS, LowMemoryProbe::class.java, group)

        val expected = expectedOutput(LowMemoryCases.DEEPEST_NESTING.getValue(group))
        assertThat(results).isEqualTo(ChildJvm.SMALL_STACKS.associateWith { expected })
    }

    private fun expectedOutput(cases: List<LowMemoryCase>): ChildJvm.Result =
        ChildJvm.Result(exitCode = 0, cases.map { case -> "${case.description}: ${case.outcome}" })

    private companion object {
        @JvmStatic
        fun groups(): Set<String> = LowMemoryCases.GROUPS.keys

        @JvmStatic
        fun deepestPatterns(): Set<String> = LowMemoryCases.DEEPEST_NESTING.keys
    }
}
