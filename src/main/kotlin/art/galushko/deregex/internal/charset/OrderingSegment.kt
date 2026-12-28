package art.galushko.deregex.internal.charset

/**
 * Characters with consecutive code points that belong to one minterm and are neighbors in the order of generated strings.
 * All of them take [utf16Width] `char` values in a string, which is 1 or 2.
 */
internal data class OrderingSegment(
    val mintermId: Int,
    val startCodePoint: Int,
    val count: Int,
    val utf16Width: Int,
)
