package art.galushko.deregex.internal.generation

import art.galushko.deregex.CharOrdering
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.internal.compiler.AutomatonCompiler
import art.galushko.deregex.internal.limits.WorkBudget
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class WeightedCharactersTest {
    private val options = RegexOptions.builder().charOrdering(CharOrdering.CODE_POINT).build()
    private val alphabet = AutomatonCompiler.compile("[0-9]|[bdf]x|[a-g]y", options).language.alphabet

    private fun mintermOf(character: Char): Int = alphabet.minterms.indexOfFirst { minterm -> minterm.contains(character.code) }

    /** [weights] by a character of each minterm. */
    private fun charactersOf(vararg weights: Pair<Char, ULong>): WeightedCharacters = WeightedCharacters(
        alphabet,
        minterms = weights.map { (character, _) -> mintermOf(character) }.toIntArray(),
        WorkBudget("p", 1_000_000),
    ) { i -> weights[i].second }

    /** The character of every place. */
    private fun WeightedCharacters.places(): String = (0 until places).joinToString("") { place -> Character.toString(at(place).codePoint) }

    @Test
    fun everyCharacterTakesUpItsWeightInPlaces() {
        val characters = charactersOf('b' to 3UL, 'a' to 1UL)

        assertThat(characters.places()).isEqualTo("abbbcdddefffg")
        assertThat((0 until 5L).map { place -> characters.at(place).index }).containsExactly(1, 0, 0, 0, 1)
    }

    @Test
    fun charactersOfOtherMintermsHaveNoPlace() {
        assertThat(charactersOf('d' to 1UL).places()).isEqualTo("bdf")
        assertThat(charactersOf('0' to 1UL).places()).isEqualTo("0123456789")
    }

    @Test
    fun largeWeightsAreHalvedUntilTheirSumFits() {
        // Three characters with 2^62 each and four with 5 need more than 2^63 - 1 places.
        val characters = charactersOf('b' to (1UL shl 62), 'a' to 5UL)

        assertThat(characters.places).isEqualTo(3 * (1L shl 61) + 4 * 2)
        assertThat(charactersOf('b' to ULong.MAX_VALUE, 'a' to 1UL).places).isEqualTo(3 * ((1L shl 61) - 1) + 4)
    }
}
