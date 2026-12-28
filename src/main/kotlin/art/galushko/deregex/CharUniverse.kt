package art.galushko.deregex

import art.galushko.deregex.internal.charset.CodePointRangeSet

/**
 * Characters that may be generated where the pattern does not name them.
 *
 * `[^a]` matches more than a million characters, and most of them are useless as test data. The universe selects the
 * useful ones. It applies to `.`, to negated classes such as `[^a]`, `\D` and `\P{L}`, and to `\d`, `\w` and `\p{...}`.
 *
 * Characters and ranges that the pattern names, such as `é` or `[а-я]`, and whitespace classes such as `\s` do not
 * depend on the universe. If the universe has no character of `\d`, `\w` or `\p{...}`, the whole class is used. If it
 * has no character of a negated class, that class generates nothing.
 *
 * The universe never changes what a pattern matches, so [Deregex.generateNonMatching] is right for any universe.
 */
public class CharUniverse private constructor(bounds: IntArray, private val size: Int) {
    @get:JvmSynthetic
    internal val codePoints: CodePointRangeSet = CodePointRangeSet.ofPackedRanges(bounds)

    override fun equals(other: Any?): Boolean =
        this === other || (other is CharUniverse && codePoints == other.codePoints)

    override fun hashCode(): Int = codePoints.hashCode()

    override fun toString(): String = "CharUniverse(size=$size)"

    public companion object {
        /** Printable ASCII characters, `U+0020` to `U+007E`. */
        @JvmField
        public val ASCII_PRINTABLE: CharUniverse = of(CodePointRangeSet.ofRanges(' '..'~'))

        /** All ASCII characters, `U+0000` to `U+007F`. */
        @JvmField
        public val ASCII: CharUniverse = of(CodePointRangeSet.ofRanges('\u0000'..'\u007F'))

        /** Printable ASCII and Latin-1 characters, `U+0020` to `U+007E` and `U+00A1` to `U+00FF`. */
        @JvmField
        public val LATIN_1_PRINTABLE: CharUniverse = of(CodePointRangeSet.ofRanges(' '..'~', '\u00A1'..'\u00FF'))

        /** Characters of the Basic Multilingual Plane, `U+0000` to `U+FFFF` without surrogates. */
        @JvmField
        public val BMP: CharUniverse = of(CodePointRangeSet.ofRanges('\u0000'..'\uFFFF'))

        /** All of Unicode, `U+0000` to `U+10FFFF` without surrogates. */
        @JvmField
        public val UNICODE: CharUniverse = of(CodePointRangeSet.ofRange(0, CodePointRangeSet.MAX_CODE_POINT))

        /**
         * Creates a universe of the characters in [chars]. Their order and repetitions do not matter.
         *
         * @throws IllegalArgumentException if [chars] is empty or contains an unpaired surrogate.
         */
        @JvmStatic
        public fun ofChars(chars: String): CharUniverse {
            require(chars.isNotEmpty()) { "chars must not be empty" }
            return of(CodePointRangeSet.ofChars(chars, name = "chars"))
        }

        /**
         * Kotlin adds a public constructor for this object to the class file, with the parameters of the private one. That is
         * why the private one does not take a [CodePointRangeSet], which is internal.
         */
        private fun of(codePoints: CodePointRangeSet): CharUniverse = CharUniverse(codePoints.toRawIntervals(), codePoints.size)
    }
}
