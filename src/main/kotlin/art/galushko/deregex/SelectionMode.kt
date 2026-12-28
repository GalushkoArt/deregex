package art.galushko.deregex

/** Decides which matching string belongs to an index. */
public sealed class SelectionMode {
    /**
     * Index `n` is the string number `n` in shortlex order: shorter strings come first, and strings with the same length
     * are ordered by [CharOrdering]. Every matching string appears exactly once.
     */
    public data object Sequential : SelectionMode()

    /**
     * Index `n` is a random string that depends only on [seed] and `n`. Strings can repeat.
     *
     * The length is chosen first. All possible lengths from the shortest one up to 64 more have the same chance, and
     * longer strings are never chosen. Use [Deregex.withLength] to sample other lengths.
     *
     * One of the strings with that length is chosen then. If there are at most [Long.MAX_VALUE] of them, all have the same
     * weight. If there are more, or if [Deregex.cardinality] cannot count them, some can be much more likely than others.
     *
     * The strings are meant as test data. They come from [java.util.Random], so they are neither fit for statistics nor
     * for secrets such as passwords.
     *
     * The [algorithm](https://github.com/GalushkoArt/deregex/blob/main/docs/random-sampling.md) is part of the API.
     * Another string for the same seed and index is a breaking change, like the removal of a method. The only exception is a
     * pattern for which [Deregex.cardinality] reports [CardinalityUnknownReason.STATE_LIMIT_EXCEEDED], because a new version
     * may be able to count its strings.
     *
     * @property seed any number. Different seeds give unrelated strings
     */
    public class Random(public val seed: Long) : SelectionMode() {
        override fun equals(other: Any?): Boolean = other is Random && seed == other.seed

        override fun hashCode(): Int = seed.hashCode()

        override fun toString(): String = "Random(seed=$seed)"
    }
}
