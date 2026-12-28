package art.galushko.deregex

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/** Selection modes are values, so that options that contain them can be compared. */
class SelectionModeTest {
    @Test
    fun randomModesWithTheSameSeedAreEqual() {
        assertThat(SelectionMode.Random(42L)).isEqualTo(SelectionMode.Random(42L)).hasSameHashCodeAs(SelectionMode.Random(42L))
        assertThat(SelectionMode.Random(42L)).isNotEqualTo(SelectionMode.Random(43L)).isNotEqualTo(SelectionMode.Sequential)
    }

    @Test
    fun textShowsTheSeed() {
        assertThat(SelectionMode.Random(42L)).hasToString("Random(seed=42)")
        assertThat(SelectionMode.Sequential).hasToString("Sequential")
    }

    @Test
    fun modeDecidesBetweenOrderAndChance() {
        val pattern = "[a-z]{3}"
        val random = RegexOptions.builder().selection(SelectionMode.Random(42L)).build()

        assertThat(Deregex.compile(pattern).values().take(3).toList()).containsExactly("aaa", "aab", "aac")
        assertThat(Deregex.compile(pattern, random).values().take(3).toList()).isNotEqualTo(listOf("aaa", "aab", "aac"))
    }
}
