package art.galushko.deregex.internal.charset

/** The flags in effect at some position of a pattern, for example `i` and `m` behind `(?im)`. */
@JvmInline
internal value class RegexFlags private constructor(private val bits: Int) {
    /** `i` */
    val ignoresCase: Boolean get() = has(IGNORE_CASE)

    /** `m`, with which `^` and `$` match at every line. */
    val isMultiline: Boolean get() = has(MULTILINE)

    /** `s`, with which `.` matches line terminators. */
    val isDotAll: Boolean get() = has(DOT_ALL)

    /** `x`, with which whitespace and comments in the pattern are skipped. */
    val hasComments: Boolean get() = has(COMMENTS)

    /** `u` of Java, with which `i` also applies to letters outside ASCII. */
    val hasUnicodeCase: Boolean get() = has(UNICODE_CASE)

    /** `U` of Java, with which `\d`, `\w`, `\s`, and the POSIX classes follow Unicode. */
    val hasUnicodeClasses: Boolean get() = has(UNICODE_CLASSES)

    /** `d` of Java, with which only `\n` ends a line. */
    val hasUnixLines: Boolean get() = has(UNIX_LINES)

    operator fun plus(other: RegexFlags): RegexFlags = RegexFlags(bits or other.bits)

    operator fun minus(other: RegexFlags): RegexFlags = RegexFlags(bits and other.bits.inv())

    infix fun intersect(other: RegexFlags): RegexFlags = RegexFlags(bits and other.bits)

    private fun has(flag: RegexFlags): Boolean = bits and flag.bits != 0

    companion object {
        val NONE: RegexFlags = RegexFlags(0)
        val IGNORE_CASE: RegexFlags = RegexFlags(1 shl 0)
        val MULTILINE: RegexFlags = RegexFlags(1 shl 1)
        val DOT_ALL: RegexFlags = RegexFlags(1 shl 2)
        val COMMENTS: RegexFlags = RegexFlags(1 shl 3)
        val UNICODE_CASE: RegexFlags = RegexFlags(1 shl 4)
        val UNICODE_CLASSES: RegexFlags = RegexFlags(1 shl 5)
        val UNIX_LINES: RegexFlags = RegexFlags(1 shl 6)
    }
}
