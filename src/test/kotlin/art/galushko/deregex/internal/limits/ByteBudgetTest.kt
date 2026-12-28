package art.galushko.deregex.internal.limits

import art.galushko.deregex.RegexLimitExceededException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.assertj.core.api.Assertions.catchThrowableOfType
import org.junit.jupiter.api.Test

class ByteBudgetTest {
    private val budget = ByteBudget("a|b", "someMemory", limitBytes = 100)

    @Test
    fun canBeUsedUpCompletely() {
        budget.reserve(60)
        budget.reserve(40)

        assertThat(budget.usedBytes).isEqualTo(100)
        assertThat(budget.remainingBytes).isZero()
    }

    @Test
    fun reportsTheLimitThatWasExceeded() {
        budget.reserve(60)

        val failure = catchThrowableOfType(RegexLimitExceededException::class.java) { budget.reserve(41) }

        assertThat(failure.pattern).isEqualTo("a|b")
        assertThat(failure.limitName).isEqualTo("someMemory")
        assertThat(failure.limit).isEqualTo(100)
    }

    @Test
    fun aFailedReservationChangesNothing() {
        budget.reserve(60)

        assertThat(budget.tryReserve(41)).isFalse()
        assertThat(budget.tryReserve(Long.MAX_VALUE)).isFalse()

        assertThat(budget.usedBytes).isEqualTo(60)
    }

    @Test
    fun releasedBytesCanBeReservedAgain() {
        budget.reserve(100)
        budget.release(30)

        assertThat(budget.tryReserve(30)).isTrue()
        assertThat(budget.tryReserve(1)).isFalse()
    }

    @Test
    fun rejectsMoreReleasesThanReservations() {
        budget.reserve(10)

        assertThatThrownBy { budget.release(11) }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { budget.release(-1) }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { budget.reserve(-1) }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun aScopeReleasesWhatItReserved() {
        budget.reserve(10)

        val result = budget.scoped {
            budget.reserve(50)
            budget.release(20)
            "result"
        }

        assertThat(result).isEqualTo("result")
        assertThat(budget.usedBytes).isEqualTo(10)
    }

    @Test
    fun aScopeReleasesWhatItReservedWhenItFails() {
        budget.reserve(10)

        assertThatThrownBy {
            budget.scoped {
                budget.reserve(50)
                budget.reserve(50)
            }
        }.isInstanceOf(RegexLimitExceededException::class.java)

        assertThat(budget.usedBytes).isEqualTo(10)
    }
}
