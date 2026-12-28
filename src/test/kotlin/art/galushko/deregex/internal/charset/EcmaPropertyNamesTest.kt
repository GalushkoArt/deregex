package art.galushko.deregex.internal.charset

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

class EcmaPropertyNamesTest {
    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            "Any | all",
            "ASCII | ASCII",
            "ASCII_Hex_Digit, AHex | XDigit",
            "Alphabetic, Alpha | IsAlphabetic",
            "Lowercase, Lower | IsLowercase",
            "Uppercase, Upper | IsUppercase",
            "White_Space, WSpace, space | IsWhite_Space",
            "Ideographic, Ideo | IsIdeographic",
            "Join_Control, Join_C | IsJoin_Control",
            "Noncharacter_Code_Point, NChar | IsNoncharacter_Code_Point",
            "Assigned | IsAssigned",
            "Emoji | IsEmoji",
            "Emoji_Presentation, EPres | IsEmoji_Presentation",
            "Emoji_Modifier, EMod | IsEmoji_Modifier",
            "Emoji_Modifier_Base, EBase | IsEmoji_Modifier_Base",
            "Emoji_Component, EComp | IsEmoji_Component",
            "Extended_Pictographic, ExtPict | IsExtended_Pictographic",
        ],
    )
    fun binaryPropertyHasTheCharactersOfTheJavaProperty(names: String, javaName: String) {
        assertNamesMean(names, javaName)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            "Letter, L | L", "Cased_Letter, LC | LC", "Uppercase_Letter, Lu | Lu", "Lowercase_Letter, Ll | Ll", "Titlecase_Letter, Lt | Lt",
            "Modifier_Letter, Lm | Lm", "Other_Letter, Lo | Lo", "Mark, Combining_Mark, M | M", "Nonspacing_Mark, Mn | Mn",
            "Spacing_Mark, Mc | Mc", "Enclosing_Mark, Me | Me", "Number, N | N", "Decimal_Number, digit, Nd | Nd", "Letter_Number, Nl | Nl",
            "Other_Number, No | No", "Punctuation, punct, P | P", "Connector_Punctuation, Pc | Pc", "Dash_Punctuation, Pd | Pd",
            "Open_Punctuation, Ps | Ps", "Close_Punctuation, Pe | Pe", "Initial_Punctuation, Pi | Pi", "Final_Punctuation, Pf | Pf",
            "Other_Punctuation, Po | Po", "Symbol, S | S", "Math_Symbol, Sm | Sm", "Currency_Symbol, Sc | Sc", "Modifier_Symbol, Sk | Sk",
            "Other_Symbol, So | So", "Separator, Z | Z", "Space_Separator, Zs | Zs", "Line_Separator, Zl | Zl", "Paragraph_Separator, Zp | Zp",
            "Control, cntrl, Cc | Cc", "Format, Cf | Cf", "Private_Use, Co | Co", "Unassigned, Cn | Cn", "Other, C | C",
        ],
    )
    fun categoryHasTheCharactersOfTheJavaCategory(names: String, javaName: String) {
        assertNamesMean(names, javaName)
        assertNamesMean(names.split(", ").joinToString { name -> "gc=$name" }, javaName)
        assertNamesMean(names.split(", ").joinToString { name -> "General_Category=$name" }, javaName)
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            "Script=Greek, sc=Greek, sc=Grek | IsGreek",
            "sc=Old_Italic, sc=Ital | IsOld_Italic",
            "sc=SignWriting, sc=Sgnw | IsSignWriting",
            "sc=Inherited, sc=Zinh, sc=Qaai | IsInherited",
            "sc=Coptic, sc=Copt, sc=Qaac | IsCoptic",
        ],
    )
    fun scriptHasTheCharactersOfTheJavaScript(names: String, javaName: String) {
        assertNamesMean(names, javaName)
    }

    @Test
    fun hexDigitHasOnlyAsciiAndFullwidthDigits() {
        val expected = CodePointRangeSet.ofChars("0123456789ABCDEFabcdef０１２３４５６７８９ＡＢＣＤＥＦａｂｃｄｅｆ")

        assertThat(listOf("Hex_Digit", "Hex").map(::codePointsOf)).containsOnly(expected)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "", "any", "ANY", "ascii", "alphabetic", "ALPHABETIC", "WhiteSpace", "White_space", "Space", "hex", "lu", "LU", "letter", "Digit",
            "IsAlphabetic", "javaLetter", "Greek", "InGreek", "Alnum", "Foo", "gc=Any", "gc=Alphabetic", "GC=Lu", "general_category=Lu",
            "gc=", "=Lu", "sc=", "sc=greek", "sc=GREEK", "sc=GREK", "sc=Old_italic", "sc=Signwriting", "sc=Foo", "scx=greek", "script=Greek",
            "SC=Greek", "blk=Greek", "Block=Greek",
        ],
    )
    fun otherSpellingsDoNotExist(name: String) {
        assertThat(EcmaPropertyNames.find(name)).isNull()
    }

    @ParameterizedTest
    @ValueSource(strings = ["Dash", "Math", "ID_Start", "IDS", "XID_Continue", "XIDC", "Cased", "Bidi_M", "Regional_Indicator", "RI", "Radical"])
    fun someBinaryPropertiesAreUnsupported(name: String) {
        assertThat(EcmaPropertyNames.find(name)).isEqualTo(PropertyLookup.Unsupported("ECMA-262 Unicode binary property '$name'"))
    }

    @Test
    fun scriptExtensionsAndSurrogatesAreUnsupported() {
        assertThat(listOf("scx=Greek", "scx=Grek", "Script_Extensions=Greek").map(EcmaPropertyNames::find))
            .containsOnly(PropertyLookup.Unsupported("Unicode Script_Extensions property"))
        assertThat(listOf("Cs", "Surrogate", "gc=Cs", "General_Category=Surrogate").map(EcmaPropertyNames::find))
            .containsOnly(PropertyLookup.SURROGATES)
    }

    private fun assertNamesMean(names: String, javaName: String) {
        val expected = JavaRegex.charactersOf("\\p{$javaName}")
        assertThat(names.split(", ")).allSatisfy { name -> assertThat(codePointsOf(name)).isEqualTo(expected) }
    }

    private fun codePointsOf(name: String): CodePointRangeSet? =
        (EcmaPropertyNames.find(name) as? PropertyLookup.Found)?.property?.computeCodePoints()
}
