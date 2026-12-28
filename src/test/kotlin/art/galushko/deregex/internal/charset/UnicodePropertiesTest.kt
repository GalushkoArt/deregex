package art.galushko.deregex.internal.charset

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class UnicodePropertiesTest {
    @Test
    fun plainNamesMeanTheSameAsInJava() {
        assertThat(namesWithOtherCharactersThanInJava(PropertyNames.PLAIN)).isEmpty()
        assertThat(PropertyNames.PLAIN).allMatch(UnicodeProperties::isPlainName)
    }

    @Test
    fun binaryPropertiesMeanTheSameAsInJava() {
        assertThat(namesWithOtherCharactersThanInJava(PropertyNames.BINARY_PROPERTIES.map { name -> "Is$name" })).isEmpty()
    }

    @Test
    fun plainNamesMayComeBehindIs() {
        assertThat(namesWithOtherCharactersThanInJava(listOf("IsLu", "IsL", "IsLC", "IsNd", "IsL1", "IsLD", "Isall", "IsjavaLowerCase"))).isEmpty()
    }

    @Test
    fun scriptsAndBlocksMeanTheSameAsInJava() {
        val names = listOf(
            "IsGreek", "IsLatin", "IsHan", "IsArabic", "IsCommon", "IsInherited", "IsUnknown", "IsOld_Italic", "IsGrek", "IsHAN",
            "InGreek", "InBasicLatin", "InBasic Latin", "InBASIC_LATIN", "InCyrillic", "InEmoticons", "InGothic", "InCJK_Unified_Ideographs",
        )

        assertThat(namesWithOtherCharactersThanInJava(names)).isEmpty()
    }

    @Test
    fun everyScriptAndBlockOfTheJdkIsFound() {
        val scripts = Character.UnicodeScript.entries.map { script -> script.name }
        val blocks = CodePointRangeSet.ALL_UNICODE_SCALARS.codePoints().mapNotNull(Character.UnicodeBlock::of).distinct()
            .map { block -> block.toString() }.toList()

        assertThat(scripts).hasSizeGreaterThan(150).allSatisfy { script ->
            assertThat(UnicodeProperties.find("Is$script")).isNotNull()
            assertThat(UnicodeProperties.findScript(script)).isNotNull()
        }
        assertThat(blocks).hasSizeGreaterThan(300).allSatisfy { block ->
            assertThat(UnicodeProperties.find("In$block")).isNotNull()
            assertThat(UnicodeProperties.findBlock(block)).isNotNull()
        }
    }

    @Test
    fun caseMattersOnlyForNamesBehindIs() {
        assertThat(listOf("IsALPHABETIC", "Isalphabetic", "IsaLpHa", "Isgreek").map(UnicodeProperties::find)).doesNotContainNull()
        assertThat(listOf("lu", "LU", "alpha", "ALPHA", "javalowercase", "isAlphabetic", "ISAlphabetic", "Islu").mapNotNull(UnicodeProperties::find))
            .isEmpty()
    }

    @Test
    fun unknownNamesAreNotFound() {
        val names = listOf("", "Is", "In", "Foo", "IsFoo", "InFoo", "javaFoo", "IsInGreek", "Cs", "IsCs", "Lu ", "sc=Greek")

        assertThat(names.mapNotNull(UnicodeProperties::find)).isEmpty()
        assertThat(UnicodeProperties.findCategory("Alpha")).isNull()
        assertThat(UnicodeProperties.findScript("BasicLatin")).isNull()
        assertThat(UnicodeProperties.findBlock("Latin")).isNull()
    }

    @Test
    fun scriptAndBlockOfTheSameNameAreDifferentProperties() {
        val script = checkNotNull(UnicodeProperties.findScript("Greek"))
        val block = checkNotNull(UnicodeProperties.findBlock("Greek"))

        assertThat(script.name).isNotEqualTo(block.name)
        assertThat(script.computeCodePoints()).isNotEqualTo(block.computeCodePoints())
        assertThat(block.computeCodePoints()).isEqualTo(CodePointRangeSet.ofRange(0x370, 0x3FF))
    }

    private fun namesWithOtherCharactersThanInJava(names: List<String>): List<String> = names.parallelStream()
        .filter { name -> UnicodeProperties.find(name)?.computeCodePoints() != JavaRegex.charactersOf("\\p{$name}") }
        .toList()
}
