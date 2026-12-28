package art.galushko.deregex.internal.charset

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class CharacterTestsTest {
    @Test
    fun testsAgreeWithJava() {
        assertThat(CodePointRangeSet.matching(CharacterTests::isWord)).isEqualTo(JavaRegex.charactersOf("(?U)\\w"))
        assertThat(CodePointRangeSet.matching(CharacterTests::isWhiteSpace)).isEqualTo(JavaRegex.charactersOf("(?U)\\s"))
        assertThat(CodePointRangeSet.matching(CharacterTests::isVisible)).isEqualTo(JavaRegex.charactersOf("\\p{IsGraph}"))
        assertThat(CodePointRangeSet.matching(CharacterTests::isHexDigit)).isEqualTo(JavaRegex.charactersOf("\\p{IsHex_Digit}"))
        assertThat(CodePointRangeSet.matching(CharacterTests::isNoncharacter))
            .isEqualTo(JavaRegex.charactersOf("\\p{IsNoncharacter_Code_Point}"))
    }

    @Test
    fun hasTypeLooksForAnyOfTheCategories() {
        val types = CharacterTests.typesOf(Character.UPPERCASE_LETTER, Character.DECIMAL_DIGIT_NUMBER)

        assertThat("Aa1!".filter { char -> CharacterTests.hasType(char.code, types) }).isEqualTo("A1")
    }
}
