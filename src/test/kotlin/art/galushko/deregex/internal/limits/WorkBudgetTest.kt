package art.galushko.deregex.internal.limits

import art.galushko.deregex.RegexLimitExceededException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.assertj.core.api.Assertions.catchThrowableOfType
import org.junit.jupiter.api.Test

class WorkBudgetTest {
    private val budget = WorkBudget("a|b", limit = 100)

    @Test
    fun allowsExactlyTheLimit() {
        budget.charge(99)
        budget.charge(1)

        assertThat(budget.used).isEqualTo(100)
        assertThatThrownBy { budget.charge(1) }.isInstanceOf(RegexLimitExceededException::class.java)
    }

    @Test
    fun reportsTheLimitThatWasExceeded() {
        val failure = catchThrowableOfType(RegexLimitExceededException::class.java) { budget.charge(101) }

        assertThat(failure.pattern).isEqualTo("a|b")
        assertThat(failure.limitName).isEqualTo("workSteps")
        assertThat(failure.limit).isEqualTo(100)
    }

    @Test
    fun aHugeChargeDoesNotOverflow() {
        budget.charge(50)

        assertThatThrownBy { budget.charge(Long.MAX_VALUE) }.isInstanceOf(RegexLimitExceededException::class.java)
        assertThat(budget.used).isEqualTo(50)
    }

    @Test
    fun allowsAllStepsAgainAfterRestart() {
        budget.charge(100)
        budget.restart()

        budget.charge(100)

        assertThatThrownBy { budget.charge(1) }.isInstanceOf(RegexLimitExceededException::class.java)
    }

    @Test
    fun anOptionalStepIsChargedToTheWholeBudgetToo() {
        val optional = budget.limitedTo(maxSteps = 40, reserved = 10)

        optional.charge(40)

        assertThat(budget.used).isEqualTo(40)
        assertThatThrownBy { optional.charge(1) }.isInstanceOf(RegexLimitExceededException::class.java)
    }

    @Test
    fun anOptionalStepLeavesTheReservedSteps() {
        budget.charge(70)
        val optional = budget.limitedTo(maxSteps = 40, reserved = 10)

        optional.charge(20)

        assertThatThrownBy { optional.charge(1) }.isInstanceOf(RegexLimitExceededException::class.java)
        budget.charge(10)
    }

    @Test
    fun anOptionalStepGetsNothingIfTheReserveIsInUse() {
        budget.charge(95)
        val optional = budget.limitedTo(maxSteps = 40, reserved = 10)

        assertThatThrownBy { optional.charge(1) }.isInstanceOf(RegexLimitExceededException::class.java)
    }
}
