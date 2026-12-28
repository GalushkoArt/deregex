package art.galushko.deregex.testsupport

import art.galushko.deregex.RegexLimitExceededException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy

/** Asserts that [action] fails because it passes the limit [name], which is [limit]. */
internal fun assertLimitExceeded(name: String, limit: Long, action: () -> Any?) {
    assertThatThrownBy { action() }.isInstanceOfSatisfying(RegexLimitExceededException::class.java) { failure ->
        assertThat(failure.limitName to failure.limit).isEqualTo(name to limit)
    }
}
