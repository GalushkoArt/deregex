package art.galushko.deregex.internal.collections

import art.galushko.deregex.internal.limits.ByteBudget

/** Growable list of `int`s. If it has a [byteBudget], every array is charged to it before it is allocated. */
internal class IntBuffer(
    private val byteBudget: ByteBudget? = null,
    initialCapacity: Int = DEFAULT_CAPACITY,
) {
    private var values: IntArray
    private var count: Int = 0

    init {
        byteBudget?.reserve(initialCapacity * INT_BYTES)
        values = IntArray(initialCapacity)
    }

    val size: Int
        get() = count

    fun getAt(index: Int): Int = values[index]

    fun setAt(index: Int, value: Int) {
        values[index] = value
    }

    fun add(value: Int) {
        if (count == values.size) {
            grow()
        }
        values[count++] = value
    }

    fun removeLast(): Int {
        check(count > 0) { "IntBuffer is empty" }
        return values[--count]
    }

    fun clear() {
        count = 0
    }

    /** Drops every value from index [size] on. */
    fun truncate(size: Int) {
        check(size in 0..count) { "Cannot truncate $count values to $size" }
        count = size
    }

    /** Sorts the values and drops repeated ones. */
    fun sortDistinct() {
        if (count <= 1) {
            return
        }
        values.sort(0, count)
        var distinct = 1
        for (i in 1 until count) {
            if (values[i] != values[distinct - 1]) {
                values[distinct++] = values[i]
            }
        }
        count = distinct
    }

    fun toArray(): IntArray = values.copyOf(count)

    /** Empties the buffer into an array that has no spare room. The caller takes over the charge for its bytes. */
    fun detach(): IntArray {
        val detached = if (count == values.size) {
            values
        } else {
            byteBudget?.reserve(count * INT_BYTES)
            values.copyOf(count).also { byteBudget?.release(values.size * INT_BYTES) }
        }
        values = EMPTY
        count = 0
        return detached
    }

    /** Drops the values and returns the bytes to the budget. The buffer can be filled again. */
    fun release() {
        byteBudget?.release(values.size * INT_BYTES)
        values = EMPTY
        count = 0
    }

    /** Grows by half, or by what is left in the budget, but always by at least one value. */
    private fun grow() {
        val affordable = (byteBudget?.let { budget -> budget.remainingBytes / INT_BYTES } ?: Long.MAX_VALUE)
        val wanted = maxOf(DEFAULT_CAPACITY, values.size + maxOf(1, values.size / 2))
        val capacity = minOf(wanted.toLong(), maxOf(affordable, values.size + 1L)).toInt()
        byteBudget?.reserve(capacity * INT_BYTES)
        val oldBytes = values.size * INT_BYTES
        values = values.copyOf(capacity)
        byteBudget?.release(oldBytes)
    }

    companion object {
        private const val DEFAULT_CAPACITY: Int = 16
        private const val INT_BYTES: Long = 4L
        private val EMPTY: IntArray = IntArray(0)
    }
}
