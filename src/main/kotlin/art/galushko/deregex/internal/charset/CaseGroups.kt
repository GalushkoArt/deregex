package art.galushko.deregex.internal.charset

import art.galushko.deregex.RegexDialect
import art.galushko.deregex.internal.collections.IntBuffer

/**
 * The characters that match each other if case is ignored, such as `k`, `K`, and the Kelvin sign. The members of a group
 * have the same key, which is the lower case of their upper case.
 *
 * There is one letter that is the key of a group but has no other case itself, and this is where the dialects differ:
 * the lower case of `ẞ` is `ß`, but the upper case of `ß` is `ß`. In Java, `ẞ` matches both and `ß` only itself. In
 * ECMA-262, each of them matches both.
 */
internal class CaseGroups(private val dialect: RegexDialect) {
    private val groups: Map<Int, IntArray>

    /** The characters that have another case, in ascending order. */
    val casedCharacters: IntArray

    /** The members of all groups, in ascending order. */
    val members: IntArray

    init {
        val buffers = HashMap<Int, IntBuffer>()
        val cased = IntBuffer()
        for (codePoint in 0..CodePointRangeSet.MAX_CODE_POINT) {
            // All other characters are alone. Groups for more than a million of them would not fit into a small heap.
            if (hasOtherCase(codePoint) && !matchesOnlyItself(codePoint)) {
                cased.add(codePoint)
                buffers.getOrPut(keyOf(codePoint)) { IntBuffer(initialCapacity = 2) }.add(codePoint)
            }
        }
        casedCharacters = cased.toArray()
        for ((key, group) in buffers) {
            if (!hasOtherCase(key)) {
                group.add(key)
            }
        }
        groups = buffers.mapValues { (_, group) -> group.toArray() }
        members = groups.values.flatMap { group -> group.asList() }.toIntArray().apply { sort() }
    }

    /** The group that [codePoint] matches as a literal, or `null` if it matches only itself. */
    fun matchesOf(codePoint: Int): IntArray? = if (matchesOnlyItself(codePoint)) null else groups[keyOf(codePoint)]

    private fun matchesOnlyItself(codePoint: Int): Boolean = when (dialect) {
        RegexDialect.JAVA -> !hasOtherCase(codePoint)
        // Unicode folds these two only in Turkish and Azerbaijani.
        RegexDialect.ECMA_262 -> codePoint == DOTTED_CAPITAL_I || codePoint == DOTLESS_SMALL_I
    }

    companion object {
        private const val DOTTED_CAPITAL_I: Int = 0x0130
        private const val DOTLESS_SMALL_I: Int = 0x0131

        fun hasOtherCase(codePoint: Int): Boolean =
            Character.toUpperCase(codePoint) != codePoint || Character.toLowerCase(codePoint) != codePoint

        private fun keyOf(codePoint: Int): Int = Character.toLowerCase(Character.toUpperCase(codePoint))
    }
}
