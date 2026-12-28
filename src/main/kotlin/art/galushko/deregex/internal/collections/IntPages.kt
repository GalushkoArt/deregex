package art.galushko.deregex.internal.collections

import art.galushko.deregex.internal.limits.ByteBudget

/**
 * Append-only `int` list with a removable tail, kept in pages so that growing neither copies the values nor needs
 * the old and the new array at once. Only the first page grows by copying, which keeps short lists small.
 *
 * Every page is charged to [byteBudget] before it is allocated, and stays allocated for reuse after [truncate].
 */
internal class IntPages(
    private val byteBudget: ByteBudget,
) {
    private var pages: Array<IntArray> = emptyArray()
    private var reservedBytes: Long = 0L
    private var count: Int = 0

    val size: Int
        get() = count

    fun getAt(index: Int): Int = pages[index ushr PAGE_SHIFT][index and PAGE_MASK]

    fun add(value: Int) {
        val page = count ushr PAGE_SHIFT
        val offset = count and PAGE_MASK
        if (page == pages.size || offset == pages[page].size) {
            grow()
        }
        pages[page][offset] = value
        count++
    }

    /** Drops every value from index [size] on. */
    fun truncate(size: Int) {
        check(size in 0..count) { "Cannot truncate $count values to $size" }
        count = size
    }

    fun release() {
        byteBudget.release(reservedBytes)
        reservedBytes = 0L
        pages = emptyArray()
        count = 0
    }

    private fun grow() {
        val first = pages.firstOrNull()
        if (first != null && first.size < PAGE_SIZE) {
            reserve(first.size)
            pages[0] = first.copyOf(first.size * 2)
        } else {
            val newSize = if (first == null) FIRST_PAGE_SIZE else PAGE_SIZE
            reserve(newSize + PAGE_OVERHEAD)
            pages += IntArray(newSize)
        }
    }

    private fun reserve(ints: Int) {
        val bytes = ints * INT_BYTES
        byteBudget.reserve(bytes)
        reservedBytes += bytes
    }

    companion object {
        private const val INT_BYTES: Long = 4L

        /** 64 KiB, well below the size from which G1 gives an array regions of its own. */
        private const val PAGE_SHIFT: Int = 14
        private const val PAGE_SIZE: Int = 1 shl PAGE_SHIFT
        private const val PAGE_MASK: Int = PAGE_SIZE - 1
        private const val FIRST_PAGE_SIZE: Int = 16

        /** Header of a page and its entry in the page list, old and new, in `int`s. */
        private const val PAGE_OVERHEAD: Int = 8
    }
}
