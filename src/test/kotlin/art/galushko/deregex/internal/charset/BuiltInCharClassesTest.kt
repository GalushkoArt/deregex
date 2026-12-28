package art.galushko.deregex.internal.charset

import art.galushko.deregex.RegexDialect
import art.galushko.deregex.internal.charset.CodePointRangeSet.Companion.ALL_UNICODE_SCALARS
import art.galushko.deregex.internal.charset.CodePointRangeSet.Companion.ofChars
import art.galushko.deregex.internal.charset.CodePointRangeSet.Companion.ofRanges
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.util.regex.Pattern

class BuiltInCharClassesTest {
    @ParameterizedTest
    @ValueSource(strings = ["", "(?s)", "(?d)", "(?U)", "(?iu)"])
    fun classesHaveTheSameCharactersAsInJava(inlineFlags: String) {
        val flags = flagsOf(inlineFlags)

        assertThat(BuiltInCharClasses.dotSet(RegexDialect.JAVA, flags)).isEqualTo(JavaRegex.charactersOf("$inlineFlags."))
        assertThat(BuiltInCharClasses.digitSet(RegexDialect.JAVA, flags)).isEqualTo(JavaRegex.charactersOf("$inlineFlags\\d"))
        assertThat(BuiltInCharClasses.wordSet(RegexDialect.JAVA, flags)).isEqualTo(JavaRegex.charactersOf("$inlineFlags\\w"))
        assertThat(BuiltInCharClasses.spaceSet(RegexDialect.JAVA, flags, customSpaceSet = null))
            .isEqualTo(JavaRegex.charactersOf("$inlineFlags\\s"))
        assertThat(BuiltInCharClasses.JAVA_H_SPACE).isEqualTo(JavaRegex.charactersOf("$inlineFlags\\h"))
        assertThat(BuiltInCharClasses.JAVA_V_SPACE).isEqualTo(JavaRegex.charactersOf("$inlineFlags\\v"))
    }

    @Test
    fun ecmaClassesIgnoreTheFlagsOfJava() {
        val flags = RegexFlags.UNIX_LINES + RegexFlags.UNICODE_CLASSES

        assertThat(BuiltInCharClasses.dotSet(RegexDialect.ECMA_262, flags)).isEqualTo(ofChars("\n\r\u2028\u2029").complement())
        assertThat(BuiltInCharClasses.digitSet(RegexDialect.ECMA_262, flags)).isEqualTo(ofRanges('0'..'9'))
        assertThat(BuiltInCharClasses.wordSet(RegexDialect.ECMA_262, flags)).isEqualTo(ofRanges('0'..'9', 'A'..'Z', '_'..'_', 'a'..'z'))
        assertThat(BuiltInCharClasses.spaceSet(RegexDialect.ECMA_262, flags, customSpaceSet = null)).isEqualTo(
            ofChars("\t\n\u000B\u000C\r \u00A0\u1680\u2028\u2029\u202F\u205F\u3000\uFEFF").union(ofRanges('\u2000'..'\u200A')),
        )
    }

    @Test
    fun ecmaFlagsChangeTheDotAndTheWordCharacters() {
        assertThat(BuiltInCharClasses.dotSet(RegexDialect.ECMA_262, RegexFlags.DOT_ALL)).isEqualTo(ALL_UNICODE_SCALARS)
        // The long s and the Kelvin sign.
        assertThat(BuiltInCharClasses.wordSet(RegexDialect.ECMA_262, RegexFlags.IGNORE_CASE))
            .isEqualTo(BuiltInCharClasses.ASCII_WORD.union(ofChars("\u017F\u212A")))
    }

    @Test
    fun customSpaceReplacesTheSpacesOfBothDialects() {
        val space = ofChars("_")

        for (dialect in RegexDialect.entries) {
            assertThat(BuiltInCharClasses.spaceSet(dialect, RegexFlags.UNICODE_CLASSES, space)).isSameAs(space)
        }
    }

    @Test
    fun lineTerminatorsAreThoseThatTheDotLeavesOut() {
        for (dialect in RegexDialect.entries) {
            for (flags in listOf(RegexFlags.NONE, RegexFlags.UNIX_LINES)) {
                assertThat(BuiltInCharClasses.lineTerms(dialect, flags)).isEqualTo(BuiltInCharClasses.dotSet(dialect, flags).complement())
            }
        }
    }

    @Test
    fun javaFindsAWordBoundaryBehindAMarkOnALetterOrDigit() {
        val boundaryAtTheEnd = Pattern.compile("\\b\\z").matcher("")

        val bases = CodePointRangeSet.matching { base -> boundaryAtTheEnd.reset(Character.toString(base) + "\u0301").find() }
        val marks = CodePointRangeSet.matching { mark -> boundaryAtTheEnd.reset("é" + Character.toString(mark)).find() }

        assertThat(bases).isEqualTo(BuiltInCharClasses.BMP_LETTER_OR_DIGIT)
        assertThat(marks).isEqualTo(BuiltInCharClasses.ASCII_WORD.union(BuiltInCharClasses.BMP_MN))
    }

    @Test
    fun javaFindsAWordBoundaryBeforeAnyMarkOnALetterThatIsNoWordCharacter() {
        val boundaryBehindTheLetter = Pattern.compile("(?<=^é)\\b").matcher("")

        val marks = CodePointRangeSet.matching { mark -> boundaryBehindTheLetter.reset("é" + Character.toString(mark)).find() }

        assertThat(marks).isEqualTo(BuiltInCharClasses.ASCII_WORD.union(BuiltInCharClasses.ALL_MN))
    }
}
