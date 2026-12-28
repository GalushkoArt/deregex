package art.galushko.deregex.internal.collections

import art.galushko.deregex.internal.limits.ByteBudget

/**
 * Distinct ascending `int` sets numbered `0 until size` in arrival order. The last one can be removed again, so
 * a depth-first search can keep only the sets on its current path.
 *
 * [members] holds the sets back to back and [ends] the end of each. [slots] is an open-addressed index of their
 * ids ([NONE] when free), at most half full. Every array is charged to [byteBudget] before it is allocated.
 */
internal class IntSetTable(
    private val byteBudget: ByteBudget,
) {
    private val members: IntPages = IntPages(byteBudget)
    private val ends: IntPages = IntPages(byteBudget)
    private var slots: IntArray = IntArray(0)

    val size: Int
        get() = ends.size

    /** Members over all sets. */
    val memberCount: Int
        get() = startOf(size)

    /** Index of the first member of set [id]. Its members end before the start of the next set. */
    fun startOf(id: Int): Int = if (id == 0) 0 else ends.getAt(id - 1)

    fun memberAt(index: Int): Int = members.getAt(index)

    /** Id of [set], or [NONE] when the table does not hold it. */
    fun idOf(set: IntBuffer): Int = if (slots.isEmpty()) NONE else slots[slotOf(set.size, set::getAt)]

    /** Adds a [set] that [idOf] does not know under the id [size]. */
    fun add(set: IntBuffer) {
        // An earlier call may have run out of memory halfway.
        members.truncate(memberCount)
        if ((size + 1) * SLOTS_PER_SET > slots.size) {
            growSlots()
        }
        val slot = slotOf(set.size, set::getAt)
        for (i in 0 until set.size) {
            members.add(set.getAt(i))
        }
        ends.add(members.size)
        slots[slot] = size - 1
    }

    /** No set was placed after the last one, so no search has to pass its slot and the slot can simply be freed. */
    fun removeLast() {
        val id = size - 1
        check(id >= 0) { "IntSetTable is empty" }
        val start = startOf(id)
        slots[slotOfOwn(id)] = NONE
        ends.truncate(id)
        members.truncate(start)
    }

    fun release() {
        members.release()
        ends.release()
        byteBudget.release(slots.size * INT_BYTES)
        slots = IntArray(0)
    }

    private fun slotOfOwn(id: Int): Int {
        val start = startOf(id)
        return slotOf(startOf(id + 1) - start) { i -> members.getAt(start + i) }
    }

    /** Slot holding the id of the set of [count] members given by [memberOf], or the free slot where it belongs. */
    private inline fun slotOf(count: Int, memberOf: (Int) -> Int): Int {
        val mask = slots.size - 1
        var slot = hashOf(count, memberOf) and mask
        while (slots[slot] != NONE && !holds(slots[slot], count, memberOf)) {
            slot = (slot + 1) and mask
        }
        return slot
    }

    private inline fun holds(id: Int, count: Int, memberOf: (Int) -> Int): Boolean {
        val start = startOf(id)
        if (startOf(id + 1) - start != count) {
            return false
        }
        for (i in 0 until count) {
            if (members.getAt(start + i) != memberOf(i)) {
                return false
            }
        }
        return true
    }

    /** Mixes after every member, because sets such as `{i, 701 + j}` collide in a plain polynomial hash. */
    private inline fun hashOf(count: Int, memberOf: (Int) -> Int): Int {
        var hash = 0L
        for (i in 0 until count) {
            hash = (hash xor memberOf(i).toLong()) * HASH_MULTIPLIER
            hash = hash xor (hash ushr HASH_SHIFT)
        }
        return hash.toInt()
    }

    /**
     * Makes room for one more set. The reservation comes first, so a table that does not fit keeps its index. The
     * old index is dropped before the new one is allocated, so only the larger of the two ever takes memory.
     */
    private fun growSlots() {
        var newSize = INITIAL_SLOTS
        while ((size + 1) * SLOTS_PER_SET > newSize) {
            newSize *= 2
        }
        byteBudget.reserve((newSize - slots.size) * INT_BYTES)
        slots = IntArray(0)
        slots = IntArray(newSize) { NONE }
        for (id in 0 until size) {
            slots[slotOfOwn(id)] = id
        }
    }

    companion object {
        const val NONE: Int = -1
        private const val INITIAL_SLOTS: Int = 32
        private const val SLOTS_PER_SET: Int = 2
        private const val INT_BYTES: Long = 4L
        private const val HASH_MULTIPLIER: Long = -7_046_029_254_386_353_131L
        private const val HASH_SHIFT: Int = 32
    }
}
