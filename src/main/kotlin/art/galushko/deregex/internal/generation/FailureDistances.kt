package art.galushko.deregex.internal.generation

import art.galushko.deregex.internal.automaton.Automaton
import art.galushko.deregex.internal.collections.IntBuffer
import art.galushko.deregex.internal.compiler.Language
import art.galushko.deregex.internal.limits.ByteBudget
import art.galushko.deregex.internal.limits.WorkBudget

/**
 * Computes for each state of a deterministic automaton the length of the shortest string without a path from there.
 *
 * It goes backwards from the states where a character has no edge, in the order of the distance. An edge adds one or
 * two units, so only the states of the next two distances have to wait.
 */
internal class FailureDistances(
    private val language: Language,
    private val byteBudget: ByteBudget,
    private val workBudget: WorkBudget,
) {
    private val automaton = language.automaton
    private val widths = language.alphabet.widths
    private val oneUnitMinterms = widths.count { width -> width == 1 }
    private val distances: IntArray

    /** States by distance modulo the number of buckets. A state stays in an old bucket if it gets a shorter distance. */
    private val buckets = Array(LONGEST_EDGE + 1) { IntBuffer(byteBudget) }
    private var waiting: Int = 0

    init {
        byteBudget.reserve((automaton.numStates + 1) * INT_BYTES)
        distances = IntArray(automaton.numStates + 1) { Int.MAX_VALUE }
    }

    /** The result has one more entry for a string that has already failed, whose distance is 0. */
    fun compute(): IntArray {
        distances[automaton.numStates] = 0
        for (state in 0 until automaton.numStates) {
            shortestMissingWidth(state)?.let { width -> shorten(state, width) }
        }
        val edges = automaton.incomingEdges()
        var distance = 1
        while (waiting > 0) {
            val bucket = buckets[distance % buckets.size]
            for (i in 0 until bucket.size) {
                if (distances[bucket.getAt(i)] == distance) {
                    shortenSources(edges, bucket.getAt(i))
                }
            }
            waiting -= bucket.size
            bucket.clear()
            distance++
        }
        automaton.dropIncomingEdges()
        buckets.forEach(IntBuffer::release)
        return distances
    }

    /** Width of the shortest character that has no edge from [state], or `null` if each has one. */
    private fun shortestMissingWidth(state: Int): Int? {
        workBudget.charge(1L)
        val edges = automaton.outOffsets[state] until automaton.outOffsets[state + 1]
        workBudget.charge(edges.count().toLong())
        val oneUnitEdges = edges.count { edge -> widths[automaton.outMinterms[edge]] == 1 }
        return when {
            oneUnitEdges < oneUnitMinterms -> 1
            edges.count() < widths.size -> 2
            else -> null
        }
    }

    private fun shortenSources(edges: Automaton.IncomingEdges, state: Int) {
        for (edge in edges.offsets[state] until edges.offsets[state + 1]) {
            workBudget.charge(1L)
            shorten(edges.sources[edge], distances[state] + widths[edges.minterms[edge]])
        }
    }

    private fun shorten(state: Int, distance: Int) {
        if (distance < distances[state]) {
            distances[state] = distance
            buckets[distance % buckets.size].add(state)
            waiting++
        }
    }

    private companion object {
        const val LONGEST_EDGE: Int = 2
        const val INT_BYTES: Long = 4L
    }
}
