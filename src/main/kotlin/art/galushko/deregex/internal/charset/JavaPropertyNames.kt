package art.galushko.deregex.internal.charset

import java.util.Locale

/** Finds the property for a name in a `\p{...}` of `java.util.regex`, which can mean something else under some flags. */
internal object JavaPropertyNames {
    /** What the ASCII classes become under `(?U)`, which also ignores the case of their names. */
    private val UNICODE_CLASSES: Map<String, String> = mapOf(
        "LOWER" to "IsLower",
        "UPPER" to "IsUpper",
        "ALPHA" to "IsAlpha",
        "DIGIT" to "Nd",
        "ALNUM" to "IsAlnum",
        "PUNCT" to "P",
        "GRAPH" to "IsGraph",
        "PRINT" to "IsPrint",
        "BLANK" to "IsBlank",
        "CNTRL" to "Cc",
        "XDIGIT" to "IsHex_Digit",
        "SPACE" to "IsSpace",
    )

    private val CASED_CATEGORIES: Set<String> = setOf("Lu", "Ll", "Lt")
    private val CASED_METHODS: Set<String> = setOf("javaUpperCase", "javaLowerCase", "javaTitleCase")
    private val CASED_BINARY_PROPERTIES: Set<String> = setOf("UPPERCASE", "UPPER", "LOWERCASE", "LOWER", "TITLECASE")

    /** Everything that has a case. No pattern can name it. */
    private val CASED: UnicodeProperty = UnicodeProperty("any case") {
        CodePointRangeSet.matching { codePoint ->
            Character.isUpperCase(codePoint) || Character.isLowerCase(codePoint) || Character.isTitleCase(codePoint)
        }
    }

    /** Returns `null` if there is no such property. */
    fun find(name: String, flags: RegexFlags): PropertyLookup? {
        val ignoresCase = flags.ignoresCase
        val separator = name.indexOf('=')
        return when {
            separator >= 0 -> findByKey(name.substring(0, separator), name.substring(separator + 1), ignoresCase)
            name == "Cs" || name == "IsCs" -> PropertyLookup.SURROGATES
            flags.hasUnicodeClasses -> findPlain(UNICODE_CLASSES[name.uppercase(Locale.ROOT)] ?: name, ignoresCase)
            else -> findPlain(name, ignoresCase)
        }
    }

    private fun findByKey(key: String, value: String, ignoresCase: Boolean): PropertyLookup? = when (key.lowercase(Locale.ROOT)) {
        "gc", "general_category" -> when {
            value == "Cs" -> PropertyLookup.SURROGATES
            // Java accepts all of these names here, not only those of categories.
            UnicodeProperties.isPlainName(value) -> findPlain(value, ignoresCase)
            else -> null
        }
        "sc", "script" -> PropertyLookup.of(UnicodeProperties.findScript(value))
        "blk", "block" -> PropertyLookup.of(UnicodeProperties.findBlock(value))
        else -> null
    }

    private fun findPlain(name: String, ignoresCase: Boolean): PropertyLookup? =
        PropertyLookup.of(if (ignoresCase) findIgnoringCase(name) else UnicodeProperties.find(name))

    /** Under `(?i)`, a property of one case has the characters of all cases, as in `\p{Lu}`, which then matches `a`. */
    private fun findIgnoringCase(name: String): UnicodeProperty? {
        val unprefixed = name.removePrefix("Is")
        return when {
            unprefixed in CASED_CATEGORIES -> UnicodeProperties.find("LC")
            unprefixed in CASED_METHODS -> CASED
            name == "Upper" || name == "Lower" -> UnicodeProperties.find("Alpha")
            name != unprefixed && unprefixed.uppercase(Locale.ROOT) in CASED_BINARY_PROPERTIES -> CASED
            else -> UnicodeProperties.find(name)
        }
    }
}
