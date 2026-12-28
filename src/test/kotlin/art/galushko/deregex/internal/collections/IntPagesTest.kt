package art.galushko.deregex.internal.collections

import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.internal.limits.ByteBudget
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class IntPagesTest {
    private val budget = ByteBudget("p", "memory", limitBytes = 1_000_000)

    @Test
    fun keepsValuesAcrossSeveralPages() {
        val pages = IntPages(budget)

        repeat(100_000) { i -> pages.add(i * 3) }

        assertThat(pages.size).isEqualTo(100_000)
        assertThat((0 until 100_000).all { i -> pages.getAt(i) == i * 3 }).isTrue()
    }

    @Test
    fun overwritesWhatWasTruncated() {
        val pages = IntPages(budget)
        repeat(50_000, pages::add)

        pages.truncate(10)
        val usedBefore = budget.usedBytes
        repeat(20_000) { pages.add(-1) }

        assertThat(pages.size).isEqualTo(20_010)
        assertThat(pages.getAt(9)).isEqualTo(9)
        assertThat(pages.getAt(10)).isEqualTo(-1)
        assertThat(pages.getAt(20_009)).isEqualTo(-1)
        assertThat(budget.usedBytes).describedAs("pages are used again").isEqualTo(usedBefore)
        assertThatThrownBy { pages.truncate(20_011) }.isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun aShortListIsSmall() {
        IntPages(budget).add(1)

        assertThat(budget.usedBytes).isLessThan(200)
    }

    @Test
    fun paysForItsPagesAndReturnsTheBytes() {
        val pages = IntPages(budget)
        assertThatThrownBy { repeat(1_000_000, pages::add) }.isInstanceOf(RegexLimitExceededException::class.java)
        assertThat(pages.size * 4L).isLessThanOrEqualTo(budget.usedBytes)

        pages.release()

        assertThat(budget.usedBytes).isZero()
        assertThat(pages.size).isZero()
    }
}
