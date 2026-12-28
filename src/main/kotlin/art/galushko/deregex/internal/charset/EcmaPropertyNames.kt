package art.galushko.deregex.internal.charset

/**
 * Finds the property for a name in a `\p{...}` of ECMA-262. The names are case-sensitive, and most of them have a long and
 * a short form.
 */
internal object EcmaPropertyNames {
    /** The binary properties and what they are called in [UnicodeProperties]. */
    private val BINARY_PROPERTIES: Map<String, String> = mapOf(
        "Any" to "all",
        "ASCII" to "ASCII",
        "ASCII_Hex_Digit" to "XDigit",
        "AHex" to "XDigit",
        "Alphabetic" to "IsAlphabetic",
        "Alpha" to "IsAlphabetic",
        "Lowercase" to "IsLowercase",
        "Lower" to "IsLowercase",
        "Uppercase" to "IsUppercase",
        "Upper" to "IsUppercase",
        "White_Space" to "IsWhite_Space",
        "WSpace" to "IsWhite_Space",
        "space" to "IsWhite_Space",
        "Ideographic" to "IsIdeographic",
        "Ideo" to "IsIdeographic",
        "Join_Control" to "IsJoin_Control",
        "Join_C" to "IsJoin_Control",
        "Noncharacter_Code_Point" to "IsNoncharacter_Code_Point",
        "NChar" to "IsNoncharacter_Code_Point",
        "Assigned" to "IsAssigned",
        "Emoji" to "IsEmoji",
        "Emoji_Presentation" to "IsEmoji_Presentation",
        "EPres" to "IsEmoji_Presentation",
        "Emoji_Modifier" to "IsEmoji_Modifier",
        "EMod" to "IsEmoji_Modifier",
        "Emoji_Modifier_Base" to "IsEmoji_Modifier_Base",
        "EBase" to "IsEmoji_Modifier_Base",
        "Emoji_Component" to "IsEmoji_Component",
        "EComp" to "IsEmoji_Component",
        "Extended_Pictographic" to "IsExtended_Pictographic",
        "ExtPict" to "IsExtended_Pictographic",
    )

    /** Unlike in Java, the decimal digits of other scripts do not belong to it. */
    private val HEX_DIGIT: UnicodeProperty = CodePointRangeSet
        .ofRanges('0'..'9', 'A'..'F', 'a'..'f', '\uFF10'..'\uFF19', '\uFF21'..'\uFF26', '\uFF41'..'\uFF46')
        .let { digits -> UnicodeProperty("Hex_Digit") { digits } }

    /** Binary properties that ECMA-262 has but the library does not. */
    private val UNSUPPORTED_BINARY_PROPERTIES: Set<String> = setOf(
        "Bidi_Control", "Bidi_C",
        "Bidi_Mirrored", "Bidi_M",
        "Case_Ignorable", "CI",
        "Cased",
        "Changes_When_Casefolded", "CWCF",
        "Changes_When_Casemapped", "CWCM",
        "Changes_When_Lowercased", "CWL",
        "Changes_When_NFKC_Casefolded", "CWKCF",
        "Changes_When_Titlecased", "CWT",
        "Changes_When_Uppercased", "CWU",
        "Dash",
        "Default_Ignorable_Code_Point", "DI",
        "Deprecated", "Dep",
        "Diacritic", "Dia",
        "Extender", "Ext",
        "Grapheme_Base", "Gr_Base",
        "Grapheme_Extend", "Gr_Ext",
        "IDS_Binary_Operator", "IDSB",
        "IDS_Trinary_Operator", "IDST",
        "ID_Continue", "IDC",
        "ID_Start", "IDS",
        "Logical_Order_Exception", "LOE",
        "Math",
        "Pattern_Syntax", "Pat_Syn",
        "Pattern_White_Space", "Pat_WS",
        "Quotation_Mark", "QMark",
        "Radical",
        "Regional_Indicator", "RI",
        "Sentence_Terminal", "STerm",
        "Soft_Dotted", "SD",
        "Terminal_Punctuation", "Term",
        "Unified_Ideograph", "UIdeo",
        "Variation_Selector", "VS",
        "XID_Continue", "XIDC",
        "XID_Start", "XIDS",
    )

    /** The categories that have more names than the short one. */
    private val CATEGORIES: Map<String, String> = mapOf(
        "Letter" to "L",
        "Cased_Letter" to "LC",
        "Uppercase_Letter" to "Lu",
        "Lowercase_Letter" to "Ll",
        "Titlecase_Letter" to "Lt",
        "Modifier_Letter" to "Lm",
        "Other_Letter" to "Lo",
        "Mark" to "M",
        "Combining_Mark" to "M",
        "Nonspacing_Mark" to "Mn",
        "Spacing_Mark" to "Mc",
        "Enclosing_Mark" to "Me",
        "Number" to "N",
        "Decimal_Number" to "Nd",
        "digit" to "Nd",
        "Letter_Number" to "Nl",
        "Other_Number" to "No",
        "Punctuation" to "P",
        "punct" to "P",
        "Connector_Punctuation" to "Pc",
        "Dash_Punctuation" to "Pd",
        "Open_Punctuation" to "Ps",
        "Close_Punctuation" to "Pe",
        "Initial_Punctuation" to "Pi",
        "Final_Punctuation" to "Pf",
        "Other_Punctuation" to "Po",
        "Symbol" to "S",
        "Math_Symbol" to "Sm",
        "Currency_Symbol" to "Sc",
        "Modifier_Symbol" to "Sk",
        "Other_Symbol" to "So",
        "Separator" to "Z",
        "Space_Separator" to "Zs",
        "Line_Separator" to "Zl",
        "Paragraph_Separator" to "Zp",
        "Other" to "C",
        "Control" to "Cc",
        "cntrl" to "Cc",
        "Format" to "Cf",
        "Private_Use" to "Co",
        "Unassigned" to "Cn",
    )

    /** Short script names that [Character.UnicodeScript] does not know. */
    private val SCRIPT_ALIASES: Map<String, String> = mapOf(
        "Qaai" to "INHERITED",
        "Qaac" to "COPTIC",
    )

    private val SHORT_SCRIPT_NAME: Regex = Regex("[A-Z][a-z]{3}")

    /** Returns `null` if there is no such property. */
    fun find(name: String): PropertyLookup? {
        val separator = name.indexOf('=')
        return when {
            separator >= 0 -> findByKey(name.substring(0, separator), name.substring(separator + 1))
            name in UNSUPPORTED_BINARY_PROPERTIES -> PropertyLookup.Unsupported("ECMA-262 Unicode binary property '$name'")
            name == "Hex_Digit" || name == "Hex" -> PropertyLookup.of(HEX_DIGIT)
            name in BINARY_PROPERTIES -> PropertyLookup.of(UnicodeProperties.find(BINARY_PROPERTIES.getValue(name)))
            else -> findCategory(name)
        }
    }

    private fun findByKey(key: String, value: String): PropertyLookup? = when (key) {
        "gc", "General_Category" -> findCategory(value)
        "sc", "Script" -> findScript(value)?.let { script -> PropertyLookup.of(UnicodeProperties.findScript(script)) }
        "scx", "Script_Extensions" -> findScript(value)?.let { PropertyLookup.Unsupported("Unicode Script_Extensions property") }
        else -> null
    }

    private fun findCategory(name: String): PropertyLookup? = when (name) {
        "Cs", "Surrogate" -> PropertyLookup.SURROGATES
        else -> PropertyLookup.of(UnicodeProperties.findCategory(CATEGORIES[name] ?: name))
    }

    /** The name of the script in [Character.UnicodeScript], which ignores case. ECMA-262 does not. */
    private fun findScript(name: String): String? {
        SCRIPT_ALIASES[name]?.let { script -> return script }
        val script = try {
            Character.UnicodeScript.forName(name)
        } catch (_: IllegalArgumentException) {
            return null
        }
        return script.name.takeIf { name == longName(script) || name.matches(SHORT_SCRIPT_NAME) }
    }

    /** The name of [script] in the spelling of Unicode, such as `Old_Italic`. */
    private fun longName(script: Character.UnicodeScript): String = when (script) {
        Character.UnicodeScript.SIGNWRITING -> "SignWriting"
        else -> script.name.split('_').joinToString("_") { word -> word.take(1) + word.drop(1).lowercase() }
    }
}
