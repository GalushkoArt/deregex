package art.galushko.deregex.internal.parser

import art.galushko.deregex.internal.charset.EcmaPropertyNames
import art.galushko.deregex.internal.charset.JavaPropertyNames
import art.galushko.deregex.internal.charset.PropertyLookup

/** Reads the escapes that stand for a set of characters, such as `\d` and `\p{L}`. */
internal object ClassEscapeParser {
    /** Categories that Java accepts without braces, as in `\pL`. */
    private const val SINGLE_LETTER_CATEGORIES: String = "CLMNPSZ"
    private const val EMPTY_QUOTE: String = "\\Q\\E"

    /** Properties without characters above U+FFFF, for which `java.util.regex` keeps its search by `char` values. */
    private val JAVA_ASCII_PROPERTIES: Set<String> = setOf(
        "ASCII", "IsASCII", "L1", "IsL1", "Lower", "Upper", "Alpha", "Digit", "Alnum",
        "Punct", "Graph", "Print", "Blank", "Cntrl", "XDigit", "Space",
    )

    fun parseShorthand(cursor: ParserCursor, letter: Char): AtomSets {
        val isUnicodeClass = cursor.activeFlags.hasUnicodeClasses && letter in "dws"
        if (cursor.isJava && (letter.isUpperCase() || isUnicodeClass)) {
            cursor.javaUsesSupplementarySearch = true
        }
        return cursor.charSets.shorthand(letter)
    }

    fun parseProperty(cursor: ParserCursor, negated: Boolean, start: Int): AtomSets {
        val name = readPropertyName(cursor, negated, start)
        val lookup = if (cursor.isJava) JavaPropertyNames.find(name, cursor.activeFlags) else EcmaPropertyNames.find(name)
        val property = when (lookup) {
            is PropertyLookup.Found -> lookup.property
            is PropertyLookup.Unsupported -> {
                cursor.recordUnsupported(start, lookup.feature)
                return AtomSets.EMPTY
            }
            null -> cursor.syntaxError(start, "Unknown Unicode property '$name'")
        }
        if (cursor.isJava && (negated || property.name !in JAVA_ASCII_PROPERTIES)) {
            cursor.javaUsesSupplementarySearch = true
        }
        return cursor.charSets.property(property, negated)
    }

    private fun readPropertyName(cursor: ParserCursor, negated: Boolean, start: Int): String {
        if (cursor.isJava) {
            cursor.skipTrivia()
        }
        if (!cursor.tryConsume('{')) {
            if (cursor.isJava && !cursor.isEof() && cursor.peek() in SINGLE_LETTER_CATEGORIES) {
                return cursor.advance().toString()
            }
            cursor.syntaxError(start, "Expected '{' after \\${if (negated) 'P' else 'p'}")
        }
        if (cursor.isJava) {
            cursor.skipTrivia()
        }
        val nameStart = cursor.pos
        UnsupportedEscapeParser.skipBehind(cursor, '}', start, "Unclosed Unicode property escape")
        val name = cursor.pattern.substring(nameStart, cursor.pos - 1)
        return if (cursor.isJava) name.replace(EMPTY_QUOTE, "") else name
    }
}
