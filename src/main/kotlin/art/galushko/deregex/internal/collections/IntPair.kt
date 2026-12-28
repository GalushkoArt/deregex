package art.galushko.deregex.internal.collections

/** Two numbers in one `Long`. If [second] is never negative, the `Long`s sort by [first] and then by [second]. */
@JvmInline
internal value class IntPair(val packed: Long) {
    constructor(first: Int, second: Int) : this((first.toLong() shl Int.SIZE_BITS) or Integer.toUnsignedLong(second))

    val first: Int
        get() = (packed ushr Int.SIZE_BITS).toInt()

    val second: Int
        get() = packed.toInt()
}
