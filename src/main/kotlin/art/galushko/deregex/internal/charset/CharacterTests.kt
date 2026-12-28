package art.galushko.deregex.internal.charset

/** Tests for the properties that `java.util.regex` computes itself because [Character] has no method for them. */
internal object CharacterTests {
    private const val FULLWIDTH_UPPER_A: Int = 0xFF21
    private const val FULLWIDTH_UPPER_F: Int = 0xFF26
    private const val FULLWIDTH_LOWER_A: Int = 0xFF41
    private const val FULLWIDTH_LOWER_F: Int = 0xFF46
    private const val NEXT_LINE: Int = 0x0085
    private const val ZERO_WIDTH_NON_JOINER: Int = 0x200C
    private const val ZERO_WIDTH_JOINER: Int = 0x200D
    private const val NONCHARACTERS_START: Int = 0xFDD0
    private const val NONCHARACTERS_END: Int = 0xFDEF

    /** The last two code points of every block of 65,536 are noncharacters. They have these bits, whatever the last one is. */
    private const val PLANE_END_BITS: Int = 0xFFFE

    private val SEPARATOR_TYPES: Int = typesOf(Character.SPACE_SEPARATOR, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR)
    private val INVISIBLE_TYPES: Int = SEPARATOR_TYPES or typesOf(Character.CONTROL, Character.UNASSIGNED)
    private val WORD_TYPES: Int = typesOf(
        Character.NON_SPACING_MARK,
        Character.COMBINING_SPACING_MARK,
        Character.ENCLOSING_MARK,
        Character.DECIMAL_DIGIT_NUMBER,
        Character.CONNECTOR_PUNCTUATION,
    )

    /** General categories as one number, for [hasType]. */
    fun typesOf(vararg categories: Byte): Int = categories.fold(0) { types, category -> types or (1 shl category.toInt()) }

    fun hasType(codePoint: Int, types: Int): Boolean = (types and (1 shl Character.getType(codePoint))) != 0

    /** What `\w` matches under `(?U)`. */
    fun isWord(codePoint: Int): Boolean =
        Character.isAlphabetic(codePoint) || hasType(codePoint, WORD_TYPES) || codePoint in ZERO_WIDTH_NON_JOINER..ZERO_WIDTH_JOINER

    /** What `\s` matches under `(?U)`. */
    fun isWhiteSpace(codePoint: Int): Boolean =
        hasType(codePoint, SEPARATOR_TYPES) || codePoint in '\t'.code..'\r'.code || codePoint == NEXT_LINE

    fun isVisible(codePoint: Int): Boolean = !hasType(codePoint, INVISIBLE_TYPES)

    /** Java also counts the decimal digits of all scripts as hexadecimal digits. */
    fun isHexDigit(codePoint: Int): Boolean = Character.isDigit(codePoint) ||
        codePoint in 'A'.code..'F'.code ||
        codePoint in 'a'.code..'f'.code ||
        codePoint in FULLWIDTH_UPPER_A..FULLWIDTH_UPPER_F ||
        codePoint in FULLWIDTH_LOWER_A..FULLWIDTH_LOWER_F

    fun isNoncharacter(codePoint: Int): Boolean =
        (codePoint and PLANE_END_BITS) == PLANE_END_BITS || codePoint in NONCHARACTERS_START..NONCHARACTERS_END
}
