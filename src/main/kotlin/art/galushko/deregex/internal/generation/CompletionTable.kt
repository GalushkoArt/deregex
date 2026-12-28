package art.galushko.deregex.internal.generation

import art.galushko.deregex.internal.automaton.Automaton
import art.galushko.deregex.internal.automaton.MintermAlphabet
import art.galushko.deregex.internal.automaton.ReachableLengths
import art.galushko.deregex.internal.limits.ByteBudget
import art.galushko.deregex.internal.limits.WorkBudget
import art.galushko.deregex.internal.limits.saturatingTimes
import kotlin.math.ceil
import kotlin.math.sqrt

/**
 * Says how a string of [targetLength] units can be completed from each state after each prefix, so that a generator
 * never runs into a dead end.
 *
 * Row `r` counts, for every state, the strings of `r` units that lead from it to an accepting state. It follows from
 * the rows `r - 1` and `r - 2`, since a character takes one or two units. A state is left out if no prefix of
 * `targetLength - r` units reaches it.
 *
 * The rows are grouped into blocks. All of them stay in memory if they fit into the [byteBudget]. Otherwise finished
 * blocks are dropped, and [countOf] computes a block again when it needs one. For that, the two rows from which a
 * block starts are always kept. Generators ask for ever shorter remainders, so no block is computed more than twice.
 */
internal class CompletionTable(
    private val automaton: Automaton,
    private val alphabet: MintermAlphabet,
    private val lengths: ReachableLengths,
    val targetLength: Int,
    /** `false` if it only matters whether there is a completion, which takes less memory. Counts are 0 or 1 then. */
    val countsStrings: Boolean,
    private val byteBudget: ByteBudget,
    private val workBudget: WorkBudget,
) {
    /** About the square root of the number of rows, which makes the kept rows and one block equally large. */
    private val blockLength = maxOf(2, ceil(sqrt(targetLength + 1.0)).toInt())
    private val blocks = arrayOfNulls<Array<StateCounts>>(targetLength / blockLength + 1)
    private val starts = arrayOfNulls<BlockStart>(blocks.size)
    private val accumulator = StateCounts.Accumulator(automaton.numStates, countsStrings, byteBudget)

    /** Bytes of the rows in [blocks]. */
    private var blockBytes: Long = 0L

    init {
        starts[0] = BlockStart(beforeFirst = StateCounts.EMPTY, first = acceptingRow())
        for (block in blocks.indices) {
            computeBlock(block)
        }
    }

    fun countOf(state: Int, remaining: Int): ULong {
        val block = remaining / blockLength
        val rows = blocks[block] ?: computeBlock(block)
        return rows[remaining % blockLength].countOf(state)
    }

    fun canComplete(state: Int, remaining: Int): Boolean = countOf(state, remaining) > 0UL

    private fun acceptingRow(): StateCounts {
        val states = automaton.accepting.indices.filter { state -> automaton.accepting[state] && isReached(state, targetLength) }
        return StateCounts(states.toIntArray(), counts = null)
    }

    private fun computeBlock(block: Int): Array<StateCounts> {
        val firstRow = block * blockLength
        val start = requireNotNull(starts[block])
        val rows = Array(minOf(blockLength, targetLength + 1 - firstRow)) { start.first }
        reserveRow(rows[0])
        for (i in 1 until rows.size) {
            val twoBefore = if (i == 1) start.beforeFirst else rows[i - 2]
            rows[i] = computeRow(firstRow + i, rows[i - 1], twoBefore)
            reserveRow(rows[i])
        }
        if (block + 1 < blocks.size && starts[block + 1] == null) {
            val next = BlockStart(rows.last(), computeRow(firstRow + blockLength, rows.last(), rows[rows.size - 2]))
            reserveRow(next.beforeFirst)
            reserveRow(next.first)
            starts[block + 1] = next
        }
        blocks[block] = rows
        blockBytes += rows.sumOf { row -> row.estimatedBytes }
        return rows
    }

    /** Drops the finished blocks if there is no room left for [row]. */
    private fun reserveRow(row: StateCounts) {
        if (!byteBudget.tryReserve(row.estimatedBytes)) {
            blocks.fill(null)
            byteBudget.release(blockBytes)
            blockBytes = 0L
            byteBudget.reserve(row.estimatedBytes)
        }
    }

    private fun computeRow(remaining: Int, oneBefore: StateCounts, twoBefore: StateCounts): StateCounts {
        addSources(remaining, oneBefore, width = 1)
        if (alphabet.hasSupplementary) {
            addSources(remaining, twoBefore, width = 2)
        }
        return accumulator.take()
    }

    /** Adds the states that lead to the [targets] with one character of [width] units. */
    private fun addSources(remaining: Int, targets: StateCounts, width: Int) {
        val edges = automaton.incomingEdges()
        for (i in 0 until targets.size) {
            workBudget.charge(1L)
            for (edge in edges.offsets[targets.states[i]] until edges.offsets[targets.states[i] + 1]) {
                val minterm = edges.minterms[edge]
                if (alphabet.widths[minterm] == width) {
                    workBudget.charge(1L)
                    addSource(edges.sources[edge], remaining, alphabet.sizes[minterm].toULong() saturatingTimes targets.countAt(i))
                }
            }
        }
    }

    private fun addSource(state: Int, remaining: Int, count: ULong) {
        if (isReached(state, targetLength - remaining)) {
            accumulator.add(state, count)
        }
    }

    private fun isReached(state: Int, prefixLength: Int): Boolean = lengths.mayReach(state, prefixLength)

    /** The first row of a block and the row before it. */
    private class BlockStart(val beforeFirst: StateCounts, val first: StateCounts)
}
