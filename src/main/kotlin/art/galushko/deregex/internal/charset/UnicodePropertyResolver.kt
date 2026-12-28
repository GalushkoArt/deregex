package art.galushko.deregex.internal.charset

/**
 * Resolves Unicode properties to their code points. Finding them takes a scan of all code points, so the results are
 * kept in a cache that all patterns share. The cache is bounded and drops the entry that was not used for the longest
 * time.
 */
internal class UnicodePropertyResolver(
    private val maxEntries: Int,
    private val maxIntervals: Int,
) {
    private val entries = LinkedHashMap<String, CodePointRangeSet>(INITIAL_CAPACITY, LOAD_FACTOR, true)
    private var intervals: Int = 0

    val entryCount: Int
        get() = synchronized(entries) { entries.size }

    /** Number of intervals in all cached sets together, which is what determines their memory. */
    val intervalCount: Int
        get() = synchronized(entries) { intervals }

    fun resolve(property: UnicodeProperty): CodePointRangeSet {
        synchronized(entries) { entries[property.name] }?.let { cached -> return cached }
        // The scan is too slow to run it under the lock. Two threads may do it at the same time.
        val resolved = property.computeCodePoints()
        return synchronized(entries) { entries[property.name] ?: resolved.also { add(property.name, resolved) } }
    }

    private fun add(name: String, set: CodePointRangeSet) {
        if (maxEntries == 0 || set.intervalCount > maxIntervals) {
            return
        }
        val eldest = entries.values.iterator()
        while (entries.size >= maxEntries || intervals + set.intervalCount > maxIntervals) {
            intervals -= eldest.next().intervalCount
            eldest.remove()
        }
        entries[name] = set
        intervals += set.intervalCount
    }

    companion object {
        /** Work steps that the first use of a property costs a pattern, whether its set is cached or not. */
        const val SCAN_COST: Long = 65_536L
        private const val INITIAL_CAPACITY: Int = 16
        private const val LOAD_FACTOR: Float = 0.75f

        /** The resolver that all patterns use. */
        val shared: UnicodePropertyResolver = UnicodePropertyResolver(maxEntries = 64, maxIntervals = 65_536)
    }
}
