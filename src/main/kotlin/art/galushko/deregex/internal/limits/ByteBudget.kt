package art.galushko.deregex.internal.limits

import art.galushko.deregex.RegexLimitExceededException

/**
 * Memory that one part of the work may use at the same time. Callers reserve the bytes of an array before they
 * allocate it, and release them when they drop it. A reservation that does not fit throws under the name [limitName].
 */
internal class ByteBudget(
    private val pattern: String,
    private val limitName: String,
    private val limitBytes: Long,
) {
    var usedBytes: Long = 0L
        private set

    val remainingBytes: Long
        get() = limitBytes - usedBytes

    fun reserve(bytes: Long) {
        if (!tryReserve(bytes)) {
            throw RegexLimitExceededException.create(pattern, limitName, limitBytes)
        }
    }

    fun tryReserve(bytes: Long): Boolean {
        require(bytes >= 0L) { "Cannot reserve $bytes bytes" }
        if (bytes > remainingBytes) {
            return false
        }
        usedBytes += bytes
        return true
    }

    fun release(bytes: Long) {
        require(bytes in 0L..usedBytes) { "Cannot release $bytes of $usedBytes bytes" }
        usedBytes -= bytes
    }

    /** Runs [action] and then releases whatever it reserved and did not release, also when it throws. */
    inline fun <T> scoped(action: () -> T): T {
        val usedBefore = usedBytes
        try {
            return action()
        } finally {
            release(usedBytes - usedBefore)
        }
    }
}
