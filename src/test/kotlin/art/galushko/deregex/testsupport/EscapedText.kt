package art.galushko.deregex.testsupport

import java.util.Locale

/** Quotes [text] for a test name or a failure message, so that line breaks and characters without a glyph are visible. */
internal fun escaped(text: String): String = buildString {
    append('"')
    for (ch in text) {
        when (ch) {
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            in ' '..'~' -> append(ch)
            else -> append("\\u%04X".format(Locale.ROOT, ch.code))
        }
    }
    append('"')
}
