package art.galushko.deregex.internal.automaton

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class RestOfInputTest {
    @Test
    fun withoutAConditionAnythingCanFollow() {
        assertThat(RestOfInput.ANYTHING.after('a'.code)).isEqualTo(RestOfInput.ANYTHING)
        assertThat(RestOfInput.ANYTHING.after('\n'.code)).isEqualTo(RestOfInput.ANYTHING)
    }

    @Test
    fun aCarriageReturnAndALineFeedAreOneFinalLineTerminator() {
        val afterReturn = RestOfInput.FINAL_LINE_TERMINATOR.after('\r'.code)

        assertThat(afterReturn).isEqualTo(RestOfInput.FINAL_LINE_FEED)
        assertThat(afterReturn?.after('\n'.code)).isEqualTo(RestOfInput.NOTHING)
        assertThat(afterReturn?.after('\r'.code)).isNull()
    }

    @Test
    fun otherLineTerminatorsStandAlone() {
        for (terminator in listOf(0x0A, 0x85, 0x2028, 0x2029)) {
            assertThat(RestOfInput.FINAL_LINE_TERMINATOR.after(terminator)).isEqualTo(RestOfInput.NOTHING)
        }
        assertThat(RestOfInput.FINAL_LINE_TERMINATOR.after('a'.code)).isNull()
    }

    @Test
    fun nothingCanFollowTheEnd() {
        assertThat(RestOfInput.NOTHING.after('\n'.code)).isNull()
        assertThat(RestOfInput.NOTHING.after('a'.code)).isNull()
    }

    @Test
    fun theGreaterOfTwoConditionsAllowsOnlyWhatBothAllow() {
        val characters = listOf('a', '\n', '\r').map(Char::code)
        for (one in RestOfInput.entries) {
            for (other in RestOfInput.entries) {
                for (codePoint in characters) {
                    val bothAllow = one.after(codePoint) != null && other.after(codePoint) != null
                    assertThat(maxOf(one, other).after(codePoint) != null).isEqualTo(bothAllow)
                }
            }
        }
    }
}
