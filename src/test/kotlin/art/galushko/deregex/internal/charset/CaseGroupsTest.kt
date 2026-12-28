package art.galushko.deregex.internal.charset

import art.galushko.deregex.RegexDialect
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class CaseGroupsTest {
    private val java: CaseGroups = CaseGroups(RegexDialect.JAVA)
    private val ecma: CaseGroups = CaseGroups(RegexDialect.ECMA_262)

    @Test
    fun groupHasAllCharactersWithTheSameKey() {
        for (groups in listOf(java, ecma)) {
            assertThat(matches(groups, "a")).isEqualTo("Aa")
            assertThat(matches(groups, "k")).isEqualTo("Kk\u212A")
            assertThat(matches(groups, "\u212A")).isEqualTo("Kk\u212A")
            assertThat(matches(groups, "Σ")).isEqualTo("Σςσ")
            assertThat(matches(groups, "\uD801\uDC00")).isEqualTo("\uD801\uDC00\uD801\uDC28")
        }
    }

    @Test
    fun characterWithoutAnotherCaseHasNoGroup() {
        assertThat(listOf('1', ' ', 'ª', '中').mapNotNull { char -> java.matchesOf(char.code) ?: ecma.matchesOf(char.code) }).isEmpty()
    }

    @Test
    fun sharpSMatchesItsCapitalFormOnlyInEcma() {
        assertThat(matches(java, "ẞ")).isEqualTo("ßẞ")
        assertThat(matches(java, "ß")).isNull()
        assertThat(matches(ecma, "ẞ")).isEqualTo("ßẞ")
        assertThat(matches(ecma, "ß")).isEqualTo("ßẞ")
    }

    @Test
    fun turkishLettersAreInTheGroupOfIOnlyInJava() {
        assertThat("Iiİı".map { char -> matches(java, char.toString()) }).containsOnly("Iiİı")
        assertThat("Iiİı".map { char -> matches(ecma, char.toString()) }).containsExactly("Ii", "Ii", null, null)
    }

    @Test
    fun membersAlsoHaveTheKeyWithoutAnotherCase() {
        assertThat(java.members.asList()).isSorted().containsAll(java.casedCharacters.asList())
        assertThat(java.members.asList() - java.casedCharacters.toSet()).containsExactly('ß'.code)
        assertThat(java.casedCharacters.asList()).allMatch(CaseGroups::hasOtherCase)
    }

    private fun matches(groups: CaseGroups, char: String): String? =
        groups.matchesOf(char.codePointAt(0))?.sorted()?.joinToString("") { codePoint -> Character.toString(codePoint) }
}
