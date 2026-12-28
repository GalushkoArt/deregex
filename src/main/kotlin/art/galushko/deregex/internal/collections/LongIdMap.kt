package art.galushko.deregex.internal.collections

import art.galushko.deregex.internal.limits.ByteBudget

/**
 * Distinct `Long` keys numbered `0 until size` in arrival order. One instance serves a state search as its
 * visited set, its id table, and its FIFO worklist.
 *
 * [keys] keeps the keys in arrival order. [slots] is an open-addressed index holding their ids ([NONE] when
 * free), at most half full. Every array is charged to [byteBudget] before it is allocated. Growing drops the
 * index first and rebuilds it last, so `n` keys never need more than `16 * n` bytes once `n` is a power of two.
 */
internal class LongIdMap(
    private val byteBudget: ByteBudget,
) {
    private var keys: LongArray = LongArray(0)
    private var slots: IntArray = IntArray(0)
    private var count: Int = 0

    val size: Int
        get() = count

    fun keyAt(id: Int): Long = keys[id]

    /** Id of [key], or [NONE] when it was never added. */
    fun idOf(key: Long): Int = if (count == 0) NONE else slots[slotOf(key)]

    /** Adds a [key] that [idOf] does not know under the id [size]. If it runs out of memory, the map is unusable. */
    fun add(key: Long) {
        if (count == keys.size) {
            grow()
        }
        slots[slotOf(key)] = count
        keys[count++] = key
    }

    fun release() {
        byteBudget.release(keys.size * LONG_BYTES + slots.size * INT_BYTES)
        keys = LongArray(0)
        slots = IntArray(0)
        count = 0
    }

    /** Slot holding the id of [key], or the free slot where it belongs. */
    private fun slotOf(key: Long): Int {
        val mask = slots.size - 1
        var slot = (key * HASH_MULTIPLIER ushr HASH_SHIFT).toInt() and mask
        while (slots[slot] != NONE && keys[slots[slot]] != key) {
            slot = (slot + 1) and mask
        }
        return slot
    }

    private fun grow() {
        byteBudget.release(slots.size * INT_BYTES)
        slots = IntArray(0)
        val capacity = maxOf(INITIAL_CAPACITY, keys.size * 2)
        byteBudget.reserve(capacity * LONG_BYTES)
        val oldKeyBytes = keys.size * LONG_BYTES
        keys = keys.copyOf(capacity)
        byteBudget.release(oldKeyBytes)
        val slotCount = capacity * SLOTS_PER_KEY
        byteBudget.reserve(slotCount * INT_BYTES)
        slots = IntArray(slotCount) { NONE }
        for (id in 0 until count) {
            slots[slotOf(keys[id])] = id
        }
    }

    companion object {
        const val NONE: Int = -1
        private const val INITIAL_CAPACITY: Int = 256
        private const val SLOTS_PER_KEY: Int = 2
        private const val INT_BYTES: Long = 4L
        private const val LONG_BYTES: Long = 8L
        private const val HASH_MULTIPLIER: Long = -7_046_029_254_386_353_131L
        private const val HASH_SHIFT: Int = 32
    }
}
