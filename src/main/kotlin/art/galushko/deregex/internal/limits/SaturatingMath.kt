package art.galushko.deregex.internal.limits

/** Sum, or [ULong.MAX_VALUE] if it is larger. */
internal infix fun ULong.saturatingPlus(other: ULong): ULong =
    if (other > ULong.MAX_VALUE - this) ULong.MAX_VALUE else this + other

/** Product, or [ULong.MAX_VALUE] if it is larger. */
internal infix fun ULong.saturatingTimes(other: ULong): ULong =
    if (other != 0UL && this > ULong.MAX_VALUE / other) ULong.MAX_VALUE else this * other
