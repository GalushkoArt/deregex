package art.galushko.deregex

import java.math.BigInteger

/** Number of different strings that a [Deregex] can generate, see [Deregex.cardinality]. */
public sealed class Cardinality {
    /** Whether there are no strings at all. */
    public abstract val isEmpty: Boolean

    /** Whether this is an [Exact] count. */
    public abstract val isExact: Boolean

    /** The count, or `null` if it is not exact. */
    public fun exactOrNull(): BigInteger? = (this as? Exact)?.count

    /** The count, or `null` if it is not exact or does not fit in a [Long]. */
    public fun exactLongOrNull(): Long? = exactOrNull()?.takeIf { it <= MAX_LONG }?.toLong()

    /** The count, or `null` if it is not exact or does not fit in an [Int]. */
    public fun exactIntOrNull(): Int? = exactOrNull()?.takeIf { it <= MAX_INT }?.toInt()

    /** The count, or [Int.MAX_VALUE] if it is larger than that, or `null` if it is [Unknown]. */
    public fun saturatedIntOrNull(): Int? = saturatedLongOrNull()?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt()

    /** The count, or [Long.MAX_VALUE] if it is larger than that, or `null` if it is [Unknown]. */
    public fun saturatedLongOrNull(): Long? = when (this) {
        is Exact -> exactLongOrNull() ?: Long.MAX_VALUE
        is ExceedsLimit -> Long.MAX_VALUE
        is Unknown -> null
    }

    /** There are exactly [count] strings. */
    public class Exact(public val count: BigInteger) : Cardinality() {
        init {
            require(count.signum() >= 0) { "count must not be negative, was $count" }
        }

        override val isEmpty: Boolean
            get() = count.signum() == 0

        override val isExact: Boolean
            get() = true

        override fun equals(other: Any?): Boolean = other is Exact && count == other.count

        override fun hashCode(): Int = count.hashCode()

        override fun toString(): String = "Exact(count=$count)"
    }

    /**
     * There are too many strings to count them exactly, namely at least `2^(minBitLength - 1)`.
     *
     * Counting stops at `2^4096`, so [minBitLength] is 4097 in every result of [Deregex.cardinality].
     *
     * @property minBitLength the count has at least this many binary digits, always more than 64
     */
    public class ExceedsLimit(public val minBitLength: Int) : Cardinality() {
        init {
            require(minBitLength > Long.SIZE_BITS) { "minBitLength must be greater than ${Long.SIZE_BITS}, was $minBitLength" }
        }

        override val isEmpty: Boolean
            get() = false

        override val isExact: Boolean
            get() = false

        override fun equals(other: Any?): Boolean = other is ExceedsLimit && minBitLength == other.minBitLength

        override fun hashCode(): Int = minBitLength

        override fun toString(): String = "ExceedsLimit(minBitLength=$minBitLength)"
    }

    /**
     * There is at least one string, but the strings could not be counted.
     *
     * @property reason what stopped the count
     */
    public class Unknown(public val reason: CardinalityUnknownReason) : Cardinality() {
        override val isEmpty: Boolean
            get() = false

        override val isExact: Boolean
            get() = false

        override fun equals(other: Any?): Boolean = other is Unknown && reason == other.reason

        override fun hashCode(): Int = reason.hashCode()

        override fun toString(): String = "Unknown(reason=$reason)"
    }

    private companion object {
        val MAX_INT: BigInteger = BigInteger.valueOf(Int.MAX_VALUE.toLong())
        val MAX_LONG: BigInteger = BigInteger.valueOf(Long.MAX_VALUE)
    }
}
