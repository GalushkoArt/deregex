package art.galushko.deregex.internal.charset

import art.galushko.deregex.internal.charset.CharacterTests.hasType
import art.galushko.deregex.internal.charset.CharacterTests.typesOf
import art.galushko.deregex.internal.charset.CodePointRangeSet.Companion.ofChars
import art.galushko.deregex.internal.charset.CodePointRangeSet.Companion.ofRanges
import java.util.Locale

/** Computes the characters of a property. */
private typealias Members = () -> CodePointRangeSet

/**
 * All Unicode properties, by the names that `java.util.regex` has for them:
 *  - plain names: general categories like `Lu`, groups of them like `L`, ASCII classes like `Alpha`, and methods of
 *    [Character] like `javaLowerCase`
 *  - `Is` and a binary property, a category, or a script, such as `IsAlphabetic`, `IsLu`, and `IsGreek`
 *  - `In` and a block, such as `InGreek`
 *
 * What a property contains comes from the tables of [Character], so it depends on the Unicode version of the JDK.
 */
internal object UnicodeProperties {
    private val SINGLE_CATEGORIES: Map<String, Byte> = mapOf(
        "Lu" to Character.UPPERCASE_LETTER,
        "Ll" to Character.LOWERCASE_LETTER,
        "Lt" to Character.TITLECASE_LETTER,
        "Lm" to Character.MODIFIER_LETTER,
        "Lo" to Character.OTHER_LETTER,
        "Mn" to Character.NON_SPACING_MARK,
        "Mc" to Character.COMBINING_SPACING_MARK,
        "Me" to Character.ENCLOSING_MARK,
        "Nd" to Character.DECIMAL_DIGIT_NUMBER,
        "Nl" to Character.LETTER_NUMBER,
        "No" to Character.OTHER_NUMBER,
        "Pc" to Character.CONNECTOR_PUNCTUATION,
        "Pd" to Character.DASH_PUNCTUATION,
        "Ps" to Character.START_PUNCTUATION,
        "Pe" to Character.END_PUNCTUATION,
        "Pi" to Character.INITIAL_QUOTE_PUNCTUATION,
        "Pf" to Character.FINAL_QUOTE_PUNCTUATION,
        "Po" to Character.OTHER_PUNCTUATION,
        "Sm" to Character.MATH_SYMBOL,
        "Sc" to Character.CURRENCY_SYMBOL,
        "Sk" to Character.MODIFIER_SYMBOL,
        "So" to Character.OTHER_SYMBOL,
        "Zs" to Character.SPACE_SEPARATOR,
        "Zl" to Character.LINE_SEPARATOR,
        "Zp" to Character.PARAGRAPH_SEPARATOR,
        "Cc" to Character.CONTROL,
        "Cf" to Character.FORMAT,
        "Co" to Character.PRIVATE_USE,
        "Cn" to Character.UNASSIGNED,
    )

    private val SPACES: Int = typesOf(Character.SPACE_SEPARATOR)

    /** The general categories and their groups. A group has the first letter of its categories as its name. */
    private val CATEGORIES: Map<String, Members> = buildMap {
        for ((name, category) in SINGLE_CATEGORIES) {
            put(name, ofTypes(typesOf(category)))
        }
        for ((letter, members) in SINGLE_CATEGORIES.entries.groupBy { (name, _) -> name.take(1) }) {
            put(letter, ofTypes(members.fold(0) { types, (_, category) -> types or typesOf(category) }))
        }
        put("LC", ofTypes(typesOf(Character.UPPERCASE_LETTER, Character.LOWERCASE_LETTER, Character.TITLECASE_LETTER)))
    }

    private val PLAIN_NAMES: Map<String, Members> = CATEGORIES + mapOf(
        "Lower" to fixed(ofRanges('a'..'z')),
        "Upper" to fixed(ofRanges('A'..'Z')),
        "Alpha" to fixed(ofRanges('A'..'Z', 'a'..'z')),
        "Digit" to fixed(ofRanges('0'..'9')),
        "Alnum" to fixed(ofRanges('0'..'9', 'A'..'Z', 'a'..'z')),
        "XDigit" to fixed(ofRanges('0'..'9', 'A'..'F', 'a'..'f')),
        "Punct" to fixed(ofRanges('!'..'/', ':'..'@', '['..'`', '{'..'~')),
        "Graph" to fixed(ofRanges('!'..'~')),
        "Print" to fixed(ofRanges(' '..'~')),
        "Blank" to fixed(ofChars("\t ")),
        "Space" to fixed(ofChars("\t\n\u000B\u000C\r ")),
        "Cntrl" to fixed(ofRanges('\u0000'..'\u001F', '\u007F'..'\u007F')),
        "ASCII" to fixed(ofRanges('\u0000'..'\u007F')),
        "L1" to fixed(ofRanges('\u0000'..'\u00FF')),
        "LD" to matching(Character::isLetterOrDigit),
        "all" to fixed(CodePointRangeSet.ALL_UNICODE_SCALARS),
        "javaLowerCase" to matching(Character::isLowerCase),
        "javaUpperCase" to matching(Character::isUpperCase),
        "javaTitleCase" to matching(Character::isTitleCase),
        "javaAlphabetic" to matching(Character::isAlphabetic),
        "javaIdeographic" to matching(Character::isIdeographic),
        "javaLetter" to matching(Character::isLetter),
        "javaDigit" to matching(Character::isDigit),
        "javaLetterOrDigit" to matching(Character::isLetterOrDigit),
        "javaDefined" to matching(Character::isDefined),
        "javaISOControl" to matching(Character::isISOControl),
        "javaSpaceChar" to matching(Character::isSpaceChar),
        "javaWhitespace" to matching(Character::isWhitespace),
        "javaMirrored" to matching(Character::isMirrored),
        "javaJavaIdentifierStart" to matching(Character::isJavaIdentifierStart),
        "javaJavaIdentifierPart" to matching(Character::isJavaIdentifierPart),
        "javaUnicodeIdentifierStart" to matching(Character::isUnicodeIdentifierStart),
        "javaUnicodeIdentifierPart" to matching(Character::isUnicodeIdentifierPart),
        "javaIdentifierIgnorable" to matching(Character::isIdentifierIgnorable),
    )

    /** The binary properties by all of their names in upper case. The case of the name does not matter behind `Is`. */
    private val BINARY_PROPERTIES: Map<String, Members> = listOf(
        listOf("ALPHABETIC", "ALPHA") to matching(Character::isAlphabetic),
        listOf("LETTER") to matching(Character::isLetter),
        listOf("LOWERCASE", "LOWER") to matching(Character::isLowerCase),
        listOf("UPPERCASE", "UPPER") to matching(Character::isUpperCase),
        listOf("TITLECASE") to matching(Character::isTitleCase),
        listOf("IDEOGRAPHIC") to matching(Character::isIdeographic),
        listOf("DIGIT") to CATEGORIES.getValue("Nd"),
        listOf("ALNUM") to matching { codePoint -> Character.isAlphabetic(codePoint) || Character.isDigit(codePoint) },
        listOf("HEX_DIGIT", "HEXDIGIT", "XDIGIT") to matching(CharacterTests::isHexDigit),
        listOf("WORD") to matching(CharacterTests::isWord),
        listOf("PUNCTUATION", "PUNCT") to CATEGORIES.getValue("P"),
        listOf("CONTROL", "CNTRL") to CATEGORIES.getValue("Cc"),
        listOf("WHITE_SPACE", "WHITESPACE", "SPACE") to matching(CharacterTests::isWhiteSpace),
        listOf("BLANK") to matching { codePoint -> codePoint == '\t'.code || hasType(codePoint, SPACES) },
        listOf("GRAPH") to matching(CharacterTests::isVisible),
        listOf("PRINT") to matching { codePoint -> CharacterTests.isVisible(codePoint) || hasType(codePoint, SPACES) },
        listOf("ASSIGNED") to matching(Character::isDefined),
        listOf("NONCHARACTER_CODE_POINT", "NONCHARACTERCODEPOINT") to matching(CharacterTests::isNoncharacter),
        listOf("JOIN_CONTROL", "JOINCONTROL") to fixed(ofRanges('\u200C'..'\u200D')),
        listOf("EMOJI") to matching(Character::isEmoji),
        listOf("EMOJI_PRESENTATION") to matching(Character::isEmojiPresentation),
        listOf("EMOJI_MODIFIER") to matching(Character::isEmojiModifier),
        listOf("EMOJI_MODIFIER_BASE") to matching(Character::isEmojiModifierBase),
        listOf("EMOJI_COMPONENT") to matching(Character::isEmojiComponent),
        listOf("EXTENDED_PICTOGRAPHIC") to matching(Character::isExtendedPictographic),
    ).flatMap { (names, members) -> names.map { name -> name to members } }.toMap()

    /** Returns `null` if there is no property of this [name]. */
    fun find(name: String): UnicodeProperty? = property(name) {
        PLAIN_NAMES[name] ?: when {
            name.startsWith("Is") -> membersBehindIs(name.substring(2))
            name.startsWith("In") -> blockMembers(name.substring(2))
            else -> null
        }
    }

    /** Whether [name] is one of the names without a prefix. */
    fun isPlainName(name: String): Boolean = name in PLAIN_NAMES

    /** The category or group with the short name [name], such as `Lu` or `L`. */
    fun findCategory(name: String): UnicodeProperty? = property(name) { CATEGORIES[name] }

    fun findScript(script: String): UnicodeProperty? = property("sc=$script") { scriptMembers(script) }

    fun findBlock(block: String): UnicodeProperty? = property("blk=$block") { blockMembers(block) }

    private inline fun property(name: String, findMembers: () -> Members?): UnicodeProperty? =
        findMembers()?.let { members -> UnicodeProperty(name, members) }

    private fun membersBehindIs(name: String): Members? =
        BINARY_PROPERTIES[name.uppercase(Locale.ROOT)] ?: PLAIN_NAMES[name] ?: scriptMembers(name)

    private fun scriptMembers(name: String): Members? = try {
        val script = Character.UnicodeScript.forName(name)
        matching { codePoint -> Character.UnicodeScript.of(codePoint) == script }
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun blockMembers(name: String): Members? = try {
        val block = Character.UnicodeBlock.forName(name)
        matching { codePoint -> Character.UnicodeBlock.of(codePoint) == block }
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun ofTypes(types: Int): Members = matching { codePoint -> hasType(codePoint, types) }

    private fun fixed(set: CodePointRangeSet): Members = { set }

    private fun matching(predicate: (Int) -> Boolean): Members = { CodePointRangeSet.matching(predicate) }
}
