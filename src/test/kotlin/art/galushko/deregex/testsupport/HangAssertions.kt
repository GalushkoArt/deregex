package art.galushko.deregex.testsupport

import org.junit.jupiter.api.assertTimeout
import java.time.Duration

/** Result of [action]. Work that no budget bounds takes minutes, which half a minute tells from a slow machine. It does not measure speed. */
internal fun <T> assertEndsSoon(action: () -> T): T = assertTimeout(Duration.ofSeconds(30), action)
