package art.galushko.deregex.internal.charset

/** Names of Unicode properties that several tests go through. */
internal object PropertyNames {
    val CATEGORIES: List<String> = listOf(
        "L", "Lu", "Ll", "Lt", "Lm", "Lo", "LC", "M", "Mn", "Mc", "Me", "N", "Nd", "Nl", "No", "P", "Pc", "Pd", "Ps", "Pe", "Pi", "Pf",
        "Po", "S", "Sm", "Sc", "Sk", "So", "Z", "Zs", "Zl", "Zp", "C", "Cc", "Cf", "Co", "Cn",
    )

    /** The classes that are ASCII only, unless there is a `(?U)`. */
    val POSIX_CLASSES: List<String> = listOf(
        "Lower", "Upper", "Alpha", "Digit", "Alnum", "Punct", "Graph", "Print", "Blank", "Cntrl", "XDigit", "Space",
    )

    val JAVA_METHODS: List<String> = listOf(
        "javaLowerCase", "javaUpperCase", "javaTitleCase", "javaAlphabetic", "javaIdeographic", "javaLetter", "javaDigit",
        "javaLetterOrDigit", "javaDefined", "javaISOControl", "javaSpaceChar", "javaWhitespace", "javaMirrored",
        "javaJavaIdentifierStart", "javaJavaIdentifierPart", "javaUnicodeIdentifierStart", "javaUnicodeIdentifierPart",
        "javaIdentifierIgnorable",
    )

    val BINARY_PROPERTIES: List<String> = listOf(
        "Alphabetic", "Letter", "Lowercase", "Uppercase", "Titlecase", "Ideographic", "Digit", "Alnum", "Hex_Digit", "HexDigit",
        "Word", "Punctuation", "Control", "White_Space", "WhiteSpace", "Blank", "Graph", "Print", "Assigned",
        "Noncharacter_Code_Point", "NoncharacterCodePoint", "Join_Control", "JoinControl", "Emoji", "Emoji_Presentation",
        "Emoji_Modifier", "Emoji_Modifier_Base", "Emoji_Component", "Extended_Pictographic",
    )

    /** All names without a prefix that `java.util.regex` knows, except for the surrogates. */
    val PLAIN: List<String> = CATEGORIES + POSIX_CLASSES + JAVA_METHODS + listOf("ASCII", "L1", "LD", "all")
}
