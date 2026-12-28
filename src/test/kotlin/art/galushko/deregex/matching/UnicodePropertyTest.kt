package art.galushko.deregex.matching

import art.galushko.deregex.Deregex
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.testsupport.ECMA_FULL
import art.galushko.deregex.testsupport.JdkComparison
import art.galushko.deregex.testsupport.assertGenerates
import art.galushko.deregex.testsupport.assertGeneratesCharacters
import art.galushko.deregex.testsupport.assertSyntaxError
import art.galushko.deregex.testsupport.assertUnsupported
import art.galushko.deregex.testsupport.over
import art.galushko.deregex.testsupport.overUnicode
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource

/** The escapes `\p{...}` and `\P{...}`. */
class UnicodePropertyTest {
    @ParameterizedTest
    @MethodSource("javaProperties")
    fun javaPropertyMatchesTheCharactersOfTheJdk(property: String) {
        JdkComparison.assertSameCharacters("\\p{$property}", JdkComparison.ALL_CHARACTERS)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "\\P{L}", "\\P{IsAlphabetic}", "[^\\p{L}]", "[\\p{L}&&[^\\p{Lu}]]", "(?i)\\P{Lu}",
            "(?i)\\p{Lu}", "(?iu)\\p{Lu}", "(?i)\\p{Ll}", "(?i)\\p{Lt}", "(?i)\\p{IsLu}", "(?i)\\p{IsLl}", "(?i)\\p{IsLt}", "(?i)\\p{gc=Lu}",
            "(?i)\\p{gc=Ll}", "(?i)\\p{gc=Lt}", "(?i)\\p{Upper}", "(?iu)\\p{Lower}", "(?iU)\\p{Upper}", "(?iU)\\p{Lower}", "(?i)\\p{IsUppercase}",
            "(?i)\\p{javaUpperCase}", "(?i)\\p{javaLowerCase}", "(?i)\\p{gc=javaLowerCase}",
            "\\p{gc=Punct}", "\\p{GC=Punct}", "\\p{General_Category=Punct}", "\\p{gc=ASCII}", "\\p{gc=Lower}", "(?i)\\p{gc=Lower}",
            // After `gc=`, a POSIX name stays limited to ASCII even with the flag U.
            "(?U)\\p{gc=Punct}", "(?iU)\\p{gc=Lower}", "(?U)\\p{Punct}",
        ],
    )
    fun javaFlagsAndNegationMatchTheCharactersOfTheJdk(pattern: String) {
        JdkComparison.assertSameCharacters(pattern, JdkComparison.ALL_CHARACTERS)
    }

    @ParameterizedTest
    @ValueSource(strings = ["Lower", "Upper", "Alpha", "Digit", "Alnum", "Punct", "Graph", "Print", "Blank", "Cntrl", "XDigit", "Space"])
    fun javaPosixClassesMatchTheCharactersOfTheJdk(name: String) {
        JdkComparison.assertSameCharacters("\\p{$name}", JdkComparison.ALL_CHARACTERS)
        JdkComparison.assertSameCharacters("(?U)\\p{$name}", JdkComparison.ALL_CHARACTERS)
    }

    @Test
    fun javaScriptsMatchTheCharactersOfTheJdk() {
        val members = JdkComparison.ALL_CHARACTERS.groupBy { codePoint -> Character.UnicodeScript.of(codePoint) }
        val differences = Character.UnicodeScript.entries.filter { script -> generated("\\p{Is$script}") != members[script].orEmpty().toSet() }

        assertThat(differences).isEmpty()
    }

    @Test
    fun javaBlocksMatchTheCharactersOfTheJdk() {
        val members = JdkComparison.ALL_CHARACTERS
            .groupBy { codePoint -> Character.UnicodeBlock.of(codePoint)?.toString() }
            .filterKeys { block -> block != null }
        val differences = members.filter { (block, codePoints) -> generated("\\p{In$block}") != codePoints.toSet() }

        assertThat(members).hasSizeGreaterThan(300)
        assertThat(differences.keys).isEmpty()
    }

    @Test
    fun javaOneLetterPropertyNeedsNoBraces() {
        assertGeneratesCharacters("\\pL", "aZ", RegexOptions.DEFAULT.over("aZ0"))
        assertGeneratesCharacters("\\PL", "0", RegexOptions.DEFAULT.over("aZ0"))
        assertGeneratesCharacters("[\\pL]", "aZ", RegexOptions.DEFAULT.over("aZ0"))
        assertGenerates("\\pLu", "au", "Zu", options = RegexOptions.DEFAULT.over("aZ0"))
    }

    /** The JDK ignores an empty quote in the name, and trivia in front of it in comments mode. */
    @ParameterizedTest
    @ValueSource(
        strings = ["(?x)\\p{ L}", "(?x)\\p{\tL}", "(?x)\\p{#c\nL}", "(?x)\\p {L}", "\\p{\\Q\\EL}", "\\p{L\\Q\\E}", "\\p{Is\\Q\\ELatin}"],
    )
    fun javaTriviaInAPropertyIsIgnored(pattern: String) {
        assertGeneratesCharacters(pattern, "aA", RegexOptions.DEFAULT.over("aA0!"))
    }

    @Test
    fun javaTriviaInANegatedPropertyIsIgnored() {
        assertGeneratesCharacters("(?x)\\P{ L}", "0!", RegexOptions.DEFAULT.over("aA0!"))
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "(?x)\\p{ Is Latin }", "(?x)\\P{ L }", "(?x)\\p{L }", "\\p{ L}",
            // Names that only ECMA knows.
            "\\p{Letter}", "\\p{digit}", "\\p{Uppercase_Letter}", "\\p{Hex_Digit}", "\\p{Any}", "\\p{gc=Letter}", "\\p{Join_Control}",
            "\\p{Script_Extensions=Latin}", "\\p{sc=Qaai}", "\\p{sc=Qaac}",
            // Wrong case, or a wrong prefix.
            "\\p{Isascii}", "\\p{IsAscii}", "(?i)\\p{Isascii}", "\\p{Isld}", "\\p{Isl1}", "\\p{IsAll}", "\\p{isGreek}", "\\p{gc=punct}",
            "\\p{gc=lu}", "\\p{gc=All}", "\\p{gc=Hex_Digit}", "\\p{gc=IsLu}",
            // Wrong underscores.
            "\\p{IsEmojiPresentation}", "\\p{IsEmojiModifier}", "\\p{IsEmojiModifierBase}", "\\p{IsEmojiComponent}",
            "\\p{IsExtendedPictographic}", "\\p{IsWhite__Space}", "\\p{Is_Alpha}", "\\p{IsNoncharacter_CodePoint}", "(?i)\\p{IsUpper_Case}",
            "\\p{IsCased}", "\\p{InNoSuchBlock}", "\\p{blk=NoSuchBlock}", "\\p{sc=NoSuchScript}", "\\p{foo=bar}", "\\p{=}", "\\p{gc=}", "\\p{}",
            "\\p", "\\p1", "\\p{L",
        ],
    )
    fun javaRejectsUnknownNames(pattern: String) {
        JdkComparison.assertBothReject(pattern)
    }

    @Test
    fun errorNamesTheUnknownProperty() {
        assertSyntaxError("a\\p{NoSuchProperty}", 1, "Unknown Unicode property 'NoSuchProperty'")
        assertSyntaxError("[\\P{NoSuchProperty}]", 1, "Unknown Unicode property 'NoSuchProperty'")
        assertSyntaxError("\\p{sc=greek}", 0, "Unknown Unicode property 'sc=greek'", ECMA_FULL)
        assertSyntaxError("\\pL", 0, "Expected '{' after \\p", ECMA_FULL)
        assertSyntaxError("\\p{L", 0, "Unclosed Unicode property escape", ECMA_FULL)
    }

    /** Half of a surrogate pair is no character, so no value could contain it. */
    @ParameterizedTest
    @ValueSource(strings = ["\\p{Cs}", "\\P{Cs}", "\\p{IsCs}", "\\p{gc=Cs}", "\\p{general_category=Cs}"])
    fun javaSurrogateCategoryIsUnsupported(pattern: String) {
        assertThat(JdkComparison.isValidForJdk(pattern)).isTrue()
        assertUnsupported(pattern, 0, "surrogate Unicode category \\p{Cs}")
    }

    @ParameterizedTest
    @ValueSource(strings = ["\\p{Cs}", "\\p{Surrogate}", "\\p{gc=Cs}", "\\p{General_Category=Surrogate}"])
    fun ecmaSurrogateCategoryIsUnsupported(pattern: String) {
        assertUnsupported(pattern, 0, "surrogate Unicode category \\p{Cs}", ECMA_FULL)
    }

    @ParameterizedTest
    @CsvSource(
        "Letter,L", "Uppercase_Letter,Lu", "Lowercase_Letter,Ll", "Number,N", "Decimal_Number,Nd", "digit,Nd", "Punctuation,P", "punct,P",
        "Symbol,S", "Separator,Z", "gc=Lu,Lu", "gc=Letter,L", "General_Category=Uppercase_Letter,Lu", "Lu,Lu", "Any,all", "ASCII,ASCII",
        "Assigned,IsAssigned", "Alphabetic,IsAlphabetic", "Emoji,IsEmoji", "sc=Greek,IsGreek", "sc=Grek,IsGreek", "Script=Latin,IsLatin",
        "sc=SignWriting,IsSignWriting", "sc=Inherited,IsInherited", "sc=Coptic,IsCoptic",
        // Two old codes for scripts.
        "sc=Qaai,IsInherited", "Script=Qaai,IsInherited", "sc=Qaac,IsCoptic", "Script=Qaac,IsCoptic",
    )
    fun ecmaPropertyMatchesTheCharactersOfTheJavaProperty(ecma: String, java: String) {
        JdkComparison.assertSameCharacters("\\p{$ecma}", JdkComparison.ALL_CHARACTERS, ECMA_FULL, jdkPattern = "\\p{$java}")
    }

    @Test
    fun ecmaPropertiesThatTheJdkLacks() {
        assertGenerates("\\p{Join_Control}", "\u200C", "\u200D", options = ECMA_FULL.overUnicode())
        assertGenerates("\\p{Join_C}", "\u200C", "\u200D", options = ECMA_FULL.overUnicode())
        // Each of the 22 characters also has a full-width form, which ASCII_Hex_Digit leaves out.
        assertThat(Deregex.compile("\\p{Hex_Digit}", ECMA_FULL.overUnicode()).values().toList()).hasSize(44)
        assertThat(Deregex.compile("\\p{ASCII_Hex_Digit}", ECMA_FULL.overUnicode()).values().toSet())
            .isEqualTo((('0'..'9') + ('A'..'F') + ('a'..'f')).map(Char::toString).toSet())
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            // Names that only Java knows.
            "all", "L1", "LD", "Digit", "IsLatin", "InBasicLatin", "javaLowerCase", "blk=Greek", "Block=Greek", "gc=Punct",
            // The case of names and values matters.
            "letter", "GC=Lu", "general_category=Lu", "gc=lu", "gc=letter", "sc=greek", "sc=GREEK", "sc=grek", "SC=Greek", "script=Greek",
            "sc=Signwriting", "sc=NKo", "sc=qaai", "sc=qaac", "scx=greek", "SCX=Greek",
        ],
    )
    fun ecmaRejectsUnknownNames(property: String) {
        assertSyntaxError("\\p{$property}", 0, "Unknown Unicode property '$property'", ECMA_FULL)
    }

    @ParameterizedTest
    @ValueSource(strings = ["ID_Start", "ID_Continue", "IDS", "IDC", "Dash", "Math"])
    fun ecmaPropertyThatTheJdkCannotTellIsUnsupported(property: String) {
        assertUnsupported("\\p{$property}", 0, "ECMA-262 Unicode binary property '$property'", ECMA_FULL)
    }

    @ParameterizedTest
    @ValueSource(strings = ["scx=Greek", "scx=Qaai", "scx=Qaac", "Script_Extensions=Latin"])
    fun ecmaScriptExtensionsAreUnsupported(property: String) {
        assertUnsupported("\\p{$property}", 0, "Unicode Script_Extensions property", ECMA_FULL)
    }

    @Test
    fun propertyPrefersTheUniverse() {
        assertGeneratesCharacters("\\p{L}", "zA", RegexOptions.DEFAULT.over("zA0"))
        assertThat(Deregex.compile("\\p{L}", RegexOptions.DEFAULT.over("0123")).generate()).isEqualTo("a")
        // ASCII has no Greek letter, so the first of all Greek characters comes first.
        assertThat(Deregex.compile("\\p{IsGreek}").generate()).isEqualTo("\u0370")
    }

    /** The library keeps properties between patterns, which must not be visible. */
    @Test
    fun propertiesResolveTheSameWayEachTime() {
        val scripts = Character.UnicodeScript.entries.map { script -> script.name }.filter { script -> script != "UNKNOWN" }
        val patterns = listOf("^[\\p{L}\\p{M}\\p{N}\\p{P}\\p{Zs}]{1,50}$", scripts.take(62).joinToString("") { script -> "\\p{Is$script}?" })

        for (pattern in patterns) {
            val first = Deregex.compile(pattern)
            val second = Deregex.compile(pattern)

            assertThat(second.values().take(200).toList()).isEqualTo(first.values().take(200).toList())
            assertThat(second.cardinality()).isEqualTo(first.cardinality())
        }
    }

    companion object {
        private fun generated(pattern: String): Set<Int> =
            Deregex.compile(pattern, RegexOptions.DEFAULT.overUnicode()).values().map { value -> value.codePointAt(0) }.toHashSet()

        @JvmStatic
        fun javaProperties(): List<String> {
            val categories = "L Lu Ll Lt Lm Lo LC M Mn Mc Me N Nd Nl No P Pc Pd Ps Pe Pi Pf Po S Sm Sc Sk So Z Zs Zl Zp C Cc Cf Co Cn"
            val binary = "Alphabetic Ideographic Letter Lowercase Uppercase Titlecase White_Space Assigned Noncharacter_Code_Point Punctuation " +
                "Control Digit Hex_Digit Join_Control JoinControl Emoji Emoji_Presentation Emoji_Modifier Emoji_Modifier_Base Emoji_Component " +
                "Extended_Pictographic emoji_presentation ASCII all L1 javaLowerCase"
            val predicates = "LowerCase UpperCase Whitespace Mirrored Letter Digit LetterOrDigit Alphabetic Ideographic TitleCase Defined " +
                "ISOControl SpaceChar JavaIdentifierStart JavaIdentifierPart UnicodeIdentifierStart UnicodeIdentifierPart IdentifierIgnorable"
            val others = "L1 LD all ASCII sc=Greek script=greek blk=Greek InGreek InGreekAndCoptic gc=Lu general_category=Nd"

            return categories.split(' ') +
                binary.split(' ').map { name -> "Is$name" } +
                predicates.split(' ').map { name -> "java$name" } +
                others.split(' ') + "block=Greek and Coptic"
        }
    }
}
