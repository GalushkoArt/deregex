package art.galushko.deregex.internal.generation

import art.galushko.deregex.RegexLimitExceededException

/**
 * Iterator over the results of [computeNext], which returns `null` when there are no more. If it runs into a limit, every
 * later call reports the same limit, because a retry could leave out a string.
 */
internal class StringIterator(private val computeNext: () -> String?) : Iterator<String> {
    private var upcoming: String? = null
    private var finished: Boolean = false
    private var failure: RegexLimitExceededException? = null

    override fun hasNext(): Boolean {
        if (upcoming == null && !finished) {
            upcoming = findNext()
            finished = upcoming == null
        }
        return upcoming != null
    }

    override fun next(): String {
        if (!hasNext()) {
            throw NoSuchElementException("There are no more matching strings")
        }
        return requireNotNull(upcoming).also { upcoming = null }
    }

    private fun findNext(): String? {
        failure?.let { cause -> throw RegexLimitExceededException.create(cause.pattern, cause.limitName, cause.limit) }
        try {
            return computeNext()
        } catch (limitExceeded: RegexLimitExceededException) {
            failure = limitExceeded
            throw limitExceeded
        }
    }
}
