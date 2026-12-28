package art.galushko.deregex.internal.charset

import java.util.BitSet
import java.util.regex.Pattern

/** Asks `java.util.regex` which characters a pattern matches. */
internal object JavaRegex {
    private val ALL_CHARACTERS: String = textOf(CodePointRangeSet.ALL_UNICODE_SCALARS)

    /** All characters that [pattern] matches, which must match one at a time. */
    fun charactersOf(pattern: String): CodePointRangeSet {
        val found = BitSet()
        forEachMatch(pattern, ALL_CHARACTERS, found::set)
        return CodePointRangeSet.matching(found::get)
    }

    /** The code points in [text] that [pattern] matches, which must match one at a time. */
    fun matchedCodePoints(pattern: String, text: String): Set<Int> = buildSet { forEachMatch(pattern, text, ::add) }

    private inline fun forEachMatch(pattern: String, text: String, action: (Int) -> Unit) {
        val matcher = Pattern.compile(pattern).matcher(text)
        while (matcher.find()) {
            // Some patterns search `char` by `char` and also match the second half of a character above U+FFFF.
            if (!text[matcher.start()].isLowSurrogate()) {
                action(text.codePointAt(matcher.start()))
            }
        }
    }

    fun accepts(pattern: String): Boolean = runCatching { Pattern.compile(pattern) }.isSuccess

    fun textOf(characters: CodePointRangeSet): String = buildString { characters.codePoints().forEach(::appendCodePoint) }
}

internal fun CodePointRangeSet.codePoints(): Sequence<Int> =
    toRawIntervals().asList().chunked(2).asSequence().flatMap { (first, last) -> first..last }

/** The flags that [inlineFlags] sets, such as `(?iu)`. An empty string sets none. */
internal fun flagsOf(inlineFlags: String): RegexFlags = inlineFlags.filter { ch -> ch.isLetter() }.fold(RegexFlags.NONE) { flags, letter ->
    flags + when (letter) {
        'i' -> RegexFlags.IGNORE_CASE
        's' -> RegexFlags.DOT_ALL
        'd' -> RegexFlags.UNIX_LINES
        'u' -> RegexFlags.UNICODE_CASE
        'U' -> RegexFlags.UNICODE_CLASSES
        else -> error("Unknown flag $letter")
    }
}
