package art.galushko.deregex.internal.parser

import art.galushko.deregex.RegexOptions
import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.charset.CodePointRangeSet
import art.galushko.deregex.internal.charset.UnicodeProperty
import art.galushko.deregex.internal.charset.UnicodePropertyResolver
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class CharSetCacheTest {
    /** Otherwise it would depend on earlier patterns whether a pattern hits the limit. */
    @Test
    fun propertyCostsTheSameWorkWhetherItWasUsedBeforeOrNot() {
        // Pushes all other properties out of the cache that the patterns share.
        repeat(64) { i -> UnicodePropertyResolver.shared.resolve(UnicodeProperty("unused $i") { CodePointRangeSet.EMPTY }) }

        val firstUse = workStepsOf("\\p{IsCherokee}")

        assertThat(firstUse).isGreaterThanOrEqualTo(UnicodePropertyResolver.SCAN_COST)
        assertThat(workStepsOf("\\p{IsCherokee}")).isEqualTo(firstUse)
    }

    @Test
    fun patternPaysOnceForAPropertyThatItRepeats() {
        val once = workStepsOf("\\p{IsGreek}")

        assertThat(workStepsOf("\\p{IsGreek}\\p{IsGreek}\\P{IsGreek}") - once).isLessThan(UnicodePropertyResolver.SCAN_COST)
        assertThat(workStepsOf("\\p{IsGreek}\\p{IsLatin}") - once).isGreaterThanOrEqualTo(UnicodePropertyResolver.SCAN_COST)
    }

    private fun workStepsOf(pattern: String): Long {
        val context = CompileContext(pattern, RegexOptions.DEFAULT)
        RegexParser.parse(context)
        return context.workBudget.used
    }
}
