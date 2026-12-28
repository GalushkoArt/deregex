package art.galushko.deregex

/**
 * Order of characters. It decides which of two strings with the same length comes first.
 *
 * [Order of strings](https://github.com/GalushkoArt/deregex/blob/main/docs/order.md) lists the exact order.
 */
public enum class CharOrdering {
    /**
     * Characters that are easy to read come first: `a-z`, `A-Z`, `0-9`, ASCII punctuation, and the space. The characters
     * outside of ASCII follow, then line breaks and tabs, and at last other control characters.
     */
    READABLE,

    /** Ascending code points, as in a Unicode table. */
    CODE_POINT,
}
