package art.galushko.deregex.internal.parser

/**
 * Names of the capturing groups read so far. Java allows each name once. ECMA-262 also allows a name to be used again
 * in another branch of an alternation, because at most one of the two groups can take part in a match.
 */
internal class GroupNames(private val uniquePerBranch: Boolean) {
    private val declared = ArrayList<String>()

    /** The names that the next group must not have. */
    private val taken = HashSet<String>()

    /** Position to pass to [releaseSince] and [takeSince]. */
    fun mark(): Int = declared.size

    /** Returns whether [name] is still free, and takes it. */
    fun declare(name: String): Boolean {
        declared.add(name)
        return taken.add(name)
    }

    /** Frees the names declared since [mark] for the next branch of the same alternation. */
    fun releaseSince(mark: Int) {
        if (uniquePerBranch) {
            declared.subList(mark, declared.size).forEach { name -> taken.remove(name) }
        }
    }

    /** Takes the names of all branches again after the end of the alternation that started at [mark]. */
    fun takeSince(mark: Int) {
        taken.addAll(declared.subList(mark, declared.size))
    }
}
