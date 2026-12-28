package art.galushko.deregex.internal.charset

import art.galushko.deregex.RegexDialect
import art.galushko.deregex.internal.charset.CodePointRangeSet.Companion.ofChars
import art.galushko.deregex.internal.charset.CodePointRangeSet.Companion.ofRanges

/** The characters of `.`, `\d`, `\w`, `\s`, `\h`, and `\v`, and those that line anchors and word boundaries look at. */
internal object BuiltInCharClasses {
    private const val BMP_MAX: Int = 0xFFFF

    /** The only line terminator under `(?d)`. */
    val UNIX_LINE_TERMS: CodePointRangeSet = ofChars("\n")
    val JAVA_LINE_TERMS: CodePointRangeSet = ofChars("\n\r\u0085\u2028\u2029")
    val ECMA_LINE_TERMS: CodePointRangeSet = ofChars("\n\r\u2028\u2029")

    private val DOT_UNIX: CodePointRangeSet = UNIX_LINE_TERMS.complement()
    private val DOT_JAVA: CodePointRangeSet = JAVA_LINE_TERMS.complement()
    private val DOT_ECMA: CodePointRangeSet = ECMA_LINE_TERMS.complement()

    val ASCII_WORD: CodePointRangeSet = ofRanges('0'..'9', 'A'..'Z', '_'..'_', 'a'..'z')

    /** Under the `i` flag of ECMA-262, `\w` also has the long s and the Kelvin sign, because they fold to `s` and `k`. */
    val ECMA_ICASE_WORD: CodePointRangeSet = ASCII_WORD.union(ofChars("\u017F\u212A"))

    /** What `\w` matches under `(?U)`. */
    val UNICODE_WORD: CodePointRangeSet by lazy { CodePointRangeSet.matching(CharacterTests::isWord) }

    /**
     * The nonspacing marks. Next to a word boundary, Java counts a mark as a word character if it finds a letter or a digit
     * before it, perhaps with more marks between them.
     */
    val ALL_MN: CodePointRangeSet by lazy { category("Mn") }

    /**
     * The marks that Java finds on the way back to that letter or digit. It goes back `char` by `char`, and the second half
     * of a character above U+FFFF is no mark. So a mark that ends right before the boundary also has to be one of these.
     */
    val BMP_MN: CodePointRangeSet by lazy { ALL_MN.splitBmpAndSupplementary().first }

    /** The letters and digits that Java finds before a mark, for the same reason only those up to U+FFFF. */
    val BMP_LETTER_OR_DIGIT: CodePointRangeSet by lazy {
        CodePointRangeSet.matching { codePoint -> codePoint <= BMP_MAX && Character.isLetterOrDigit(codePoint) }
    }

    private val ASCII_DIGIT: CodePointRangeSet = ofRanges('0'..'9')
    private val UNICODE_DIGIT: CodePointRangeSet by lazy { category("Nd") }

    private val ASCII_SPACE: CodePointRangeSet = ofChars("\t\n\u000B\u000C\r ")
    private val UNICODE_SPACE: CodePointRangeSet by lazy { CodePointRangeSet.matching(CharacterTests::isWhiteSpace) }
    private val ECMA_SPACE: CodePointRangeSet by lazy { category("Zs").union(ofChars("\t\n\u000B\u000C\r\u2028\u2029\uFEFF")) }

    val JAVA_H_SPACE: CodePointRangeSet =
        ofRanges('\u2000'..'\u200A').union(ofChars("\t \u00A0\u1680\u180E\u202F\u205F\u3000"))
    val JAVA_V_SPACE: CodePointRangeSet = ofChars("\n\u000B\u000C\r\u0085\u2028\u2029")

    fun lineTerms(dialect: RegexDialect, flags: RegexFlags): CodePointRangeSet = when {
        dialect == RegexDialect.ECMA_262 -> ECMA_LINE_TERMS
        flags.hasUnixLines -> UNIX_LINE_TERMS
        else -> JAVA_LINE_TERMS
    }

    fun dotSet(dialect: RegexDialect, flags: RegexFlags): CodePointRangeSet = when {
        flags.isDotAll -> CodePointRangeSet.ALL_UNICODE_SCALARS
        dialect == RegexDialect.ECMA_262 -> DOT_ECMA
        flags.hasUnixLines -> DOT_UNIX
        else -> DOT_JAVA
    }

    fun digitSet(dialect: RegexDialect, flags: RegexFlags): CodePointRangeSet =
        if (dialect == RegexDialect.JAVA && flags.hasUnicodeClasses) UNICODE_DIGIT else ASCII_DIGIT

    fun wordSet(dialect: RegexDialect, flags: RegexFlags): CodePointRangeSet = when {
        dialect == RegexDialect.JAVA && flags.hasUnicodeClasses -> UNICODE_WORD
        dialect == RegexDialect.ECMA_262 && flags.ignoresCase -> ECMA_ICASE_WORD
        else -> ASCII_WORD
    }

    /** The characters of `\s`, unless [customSpaceSet] replaces them. */
    fun spaceSet(dialect: RegexDialect, flags: RegexFlags, customSpaceSet: CodePointRangeSet?): CodePointRangeSet = when {
        customSpaceSet != null -> customSpaceSet
        dialect == RegexDialect.ECMA_262 -> ECMA_SPACE
        flags.hasUnicodeClasses -> UNICODE_SPACE
        else -> ASCII_SPACE
    }

    private fun category(name: String): CodePointRangeSet =
        UnicodePropertyResolver.shared.resolve(checkNotNull(UnicodeProperties.findCategory(name)))
}
