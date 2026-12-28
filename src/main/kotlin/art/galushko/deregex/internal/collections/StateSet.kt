package art.galushko.deregex.internal.collections

import art.galushko.deregex.internal.limits.ByteBudget
import java.util.BitSet

/**
 * Set of numbers below [capacity] that also remembers the order in which they were added. It can serve as the
 * worklist of a search, since members may be added while others are read by index.
 */
internal class StateSet(capacity: Int, private val byteBudget: ByteBudget) {
    private val membershipBytes = capacity / BITS_PER_BYTE + 1L
    private val membership: BitSet
    private val members: IntBuffer

    init {
        byteBudget.reserve(membershipBytes)
        membership = BitSet(capacity)
        members = IntBuffer(byteBudget)
    }

    val size: Int
        get() = members.size

    operator fun contains(state: Int): Boolean = membership.get(state)

    fun getAt(index: Int): Int = members.getAt(index)

    /** Adds [state] and tells whether it is new. */
    fun add(state: Int): Boolean {
        if (membership.get(state)) {
            return false
        }
        // The buffer may run out of memory, and must not leave a member behind that it does not list.
        members.add(state)
        membership.set(state)
        return true
    }

    /** Takes less time than a new set if only a few states were added. */
    fun clear() {
        for (i in 0 until members.size) {
            membership.clear(members.getAt(i))
        }
        members.clear()
    }

    fun toSortedArray(): IntArray = members.toArray().apply { sort() }

    fun release() {
        byteBudget.release(membershipBytes)
        members.release()
    }

    private companion object {
        const val BITS_PER_BYTE: Int = 8
    }
}
