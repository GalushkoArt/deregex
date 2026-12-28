package art.galushko.deregex.internal.collections

import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.internal.limits.ByteBudget
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.util.Random

class IntSetTableTest {
    private val budget = ByteBudget("p", "memory", limitBytes = 10_000_000)
    private val table = IntSetTable(budget)

    private fun bufferOf(values: Collection<Int>): IntBuffer = IntBuffer().also { buffer -> values.forEach(buffer::add) }

    private fun setAt(id: Int): List<Int> {
        val end = if (id + 1 < table.size) table.startOf(id + 1) else table.memberCount
        return (table.startOf(id) until end).map(table::memberAt)
    }

    @Test
    fun numbersSetsInTheOrderOfArrival() {
        val sets = listOf(listOf(1, 2), emptyList(), listOf(1), listOf(1, 2, 3))

        sets.forEach { set -> table.add(bufferOf(set)) }

        assertThat(table.size).isEqualTo(4)
        assertThat(sets.map { set -> table.idOf(bufferOf(set)) }).containsExactly(0, 1, 2, 3)
        assertThat((0 until 4).map(::setAt)).isEqualTo(sets)
        assertThat(table.idOf(bufferOf(listOf(2)))).isEqualTo(IntSetTable.NONE)
    }

    @Test
    fun knowsNothingAtFirst() {
        assertThat(table.idOf(bufferOf(listOf(1)))).isEqualTo(IntSetTable.NONE)
        assertThatThrownBy { table.removeLast() }.isInstanceOf(IllegalStateException::class.java)
    }

    /** Adds and removes at random, like a depth-first search, and compares with a plain list of sets. */
    @Test
    fun findsExactlyTheSetsThatWereNotRemoved() {
        val random = Random(1)
        val expected = ArrayList<List<Int>>()
        val removed = HashSet<List<Int>>()
        repeat(20_000) {
            val set = List(random.nextInt(4)) { random.nextInt(40) }.distinct().sorted()
            val known = expected.indexOf(set)
            assertThat(table.idOf(bufferOf(set))).isEqualTo(if (known >= 0) known else IntSetTable.NONE)
            if (known < 0 && expected.size < 300) {
                table.add(bufferOf(set))
                expected.add(set)
                removed.remove(set)
            } else if (expected.isNotEmpty() && random.nextInt(3) > 0) {
                table.removeLast()
                removed.add(expected.removeLast())
            }
        }
        assertThat(table.size).isEqualTo(expected.size)
        assertThat(expected.indices.map(::setAt)).isEqualTo(expected)
        assertThat(removed).isNotEmpty.allSatisfy { set -> assertThat(table.idOf(bufferOf(set))).isEqualTo(IntSetTable.NONE) }
    }

    @Test
    fun findsSetsThatOnlyDifferInOneOfTwoMembers() {
        val sets = (0 until 60).flatMap { i -> (0 until 60).map { j -> listOf(i, 701 + j) } }

        sets.forEach { set -> table.add(bufferOf(set)) }

        assertThat(sets.map { set -> table.idOf(bufferOf(set)) }).isEqualTo(sets.indices.toList())
    }

    @Test
    fun staysUsableAfterItRanOutOfMemory() {
        val small = IntSetTable(ByteBudget("p", "memory", limitBytes = 600))
        assertThatThrownBy { repeat(100) { i -> small.add(bufferOf(listOf(i, i + 1, i + 2))) } }
            .isInstanceOf(RegexLimitExceededException::class.java)
        val size = small.size

        assertThat(size).isPositive()
        assertThat((0 until size).map { i -> small.idOf(bufferOf(listOf(i, i + 1, i + 2))) }).isEqualTo((0 until size).toList())
        assertThat(small.memberCount).isEqualTo(3 * size)
    }

    @Test
    fun growsAsSoonAsThereIsMemoryAgain() {
        val sets = List(100) { i -> listOf(i, i + 1, i + 2) }
        // Memory runs out at every place where the table asks for more.
        for (bytesLeft in 0L until 3_000L step 4) {
            val shared = ByteBudget("p", "memory", limitBytes = 100_000)
            val usedByOthers = shared.remainingBytes - bytesLeft
            shared.reserve(usedByOthers)
            val small = IntSetTable(shared)
            assertThatThrownBy { sets.forEach { set -> small.add(bufferOf(set)) } }.isInstanceOf(RegexLimitExceededException::class.java)

            shared.release(usedByOthers)
            sets.drop(small.size).forEach { set -> small.add(bufferOf(set)) }

            assertThat(sets.map { set -> small.idOf(bufferOf(set)) }).describedAs("$bytesLeft bytes").isEqualTo(sets.indices.toList())
        }
    }

    @Test
    fun returnsItsBytes() {
        repeat(1_000) { i -> table.add(bufferOf(listOf(i))) }

        table.release()

        assertThat(budget.usedBytes).isZero()
        assertThat(table.size).isZero()
    }
}
