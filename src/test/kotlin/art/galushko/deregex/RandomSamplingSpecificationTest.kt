package art.galushko.deregex

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigInteger
import java.util.Random

/**
 * Implements `docs/random-sampling.md` a second time, on automata that are written by hand, and compares the strings. If
 * this test fails, seeds of users give other strings than before.
 */
class RandomSamplingSpecificationTest {
    /** Characters that lead to the same state. */
    private class Edge(val characters: String, val target: Int)

    /** A deterministic automaton that starts in state 0. */
    private class ReferenceAutomaton(private val edges: List<List<Edge>>, private val accepting: Set<Int>) {
        private val counts = HashMap<Pair<Int, Int>, BigInteger>()

        fun countStrings(state: Int, length: Int): BigInteger = when {
            length < 0 -> BigInteger.ZERO
            length == 0 -> if (state in accepting) BigInteger.ONE else BigInteger.ZERO
            else -> counts.getOrPut(state to length) {
                edges[state].sumOf { edge -> edge.characters.length.toBigInteger() * countStrings(edge.target, length - 1) }
            }
        }

        fun sample(seed: Long, index: Long, lengths: IntRange): String {
            val random = Random(mix(seed, index))
            val possible = lengths.filter { length -> countStrings(0, length).signum() > 0 }
            val length = random.choose(possible.filter { length -> length <= possible.first() + 64 })
            val strings = countStrings(0, length)
            return if (strings <= LARGEST_LONG) {
                stringAt(random.numberBelow(strings.toLong()), length)
            } else {
                chooseCharacters(random, length)
            }
        }

        /** The characters that can come next, in the order of [CharOrdering.READABLE], and the states that they lead to. */
        private fun candidates(state: Int): List<Pair<Char, Int>> =
            edges[state].flatMap { edge -> edge.characters.map { character -> character to edge.target } }
                .sortedBy { (character, _) -> READABLE_PRINTABLE.indexOf(character) }

        private fun stringAt(number: Long, length: Int): String {
            var rest = number.toBigInteger()
            var state = 0
            return buildString {
                while (this.length < length) {
                    val (character, target) = candidates(state).first { (_, target) ->
                        val completions = countStrings(target, length - this.length - 1)
                        (rest < completions).also { found -> if (!found) rest -= completions }
                    }
                    append(character)
                    state = target
                }
            }
        }

        private fun chooseCharacters(random: Random, length: Int): String {
            var state = 0
            return buildString {
                while (this.length < length) {
                    val remaining = length - this.length - 1
                    val candidates = candidates(state).filter { (_, target) -> countStrings(target, remaining).signum() > 0 }
                    val weights = candidates.map { (_, target) -> countStrings(target, remaining).min(LARGEST_WEIGHT) }
                    val (character, target) = random.chooseWeighted(candidates, weights)
                    append(character)
                    state = target
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(longs = [0, 1, 42, -1, Long.MIN_VALUE, Long.MAX_VALUE])
    fun choosesTheStringByItsNumberIfTheCountFitsInALong(seed: Long) {
        // [a-c]{0,30} has at most 3^30 strings of one length.
        val automaton = ReferenceAutomaton(
            edges = List(31) { state -> if (state < 30) listOf(Edge("abc", state + 1)) else emptyList() },
            accepting = (0..30).toSet(),
        )

        assertSameStrings("[a-c]{0,30}", automaton, 0..30, seed)
    }

    @ParameterizedTest
    @ValueSource(longs = [0, 1, 42, -1, Long.MIN_VALUE, Long.MAX_VALUE])
    fun choosesOneCharacterAfterAnotherIfThereAreMoreStrings(seed: Long) {
        val automaton = ReferenceAutomaton(
            listOf(
                listOf(Edge("ab", 0), Edge("cefghijklmnopqrstuvwxyz", 1), Edge("d", 1)),
                listOf(Edge("d", 0)),
            ),
            accepting = setOf(0),
        )

        for (lengths in listOf(20..20, 30..30, 60..60, 63..64, 200..200, 0..1_000)) {
            assertSameStrings("(?:[ab]|[c-z]d)*", automaton, lengths, seed)
        }
    }

    /** The page must not depend on how the library treats assertions internally. */
    @Test
    fun choosesTheSameStringsIfAssertionsAreWrittenDifferently() {
        val word = ('a'..'z') + ('A'..'Z') + ('0'..'9') + '_'
        val automaton = ReferenceAutomaton(
            List(21) { state -> if (state < 20) listOf(Edge(word.joinToString(""), state + 1)) else emptyList() },
            accepting = setOf(20),
        )

        for (pattern in listOf("\\w{20}", "\\b\\w{20}\\b", "^\\w{20}$", "(?=[a-m]|[^a-m])\\w{20}(?m)$")) {
            assertSameStrings(pattern, automaton, 20..20, seed = 42)
        }
    }

    /** `a` has 10^20 times as many strings as `b`, but both numbers are too large to be told apart. */
    @Test
    fun largeWeightsAreCutOff() {
        val automaton = ReferenceAutomaton(
            listOf(listOf(Edge("a", 1), Edge("b", 41))) +
                List(40) { i -> listOf(Edge("0123456789", if (i < 39) i + 2 else 81)) } +
                List(40) { i -> listOf(Edge(if (i < 20) "0123456789" else "x", i + 42)) } +
                listOf(emptyList()),
            accepting = setOf(81),
        )

        assertSameStrings("a[0-9]{40}|b[0-9]{20}x{20}", automaton, 41..41, seed = 3)
    }

    @Test
    fun everyPossibleCharacterHasTheSameChanceIfTheCountIsUnknown() {
        val pattern = ".*a.{20}b.*"
        val length = 30
        val sampler = compile(pattern, seed = 7, length..length)
        assertThat(sampler.cardinality()).isEqualTo(Cardinality.Unknown(CardinalityUnknownReason.STATE_LIMIT_EXCEEDED))

        for (index in 0L until 200L) {
            val random = Random(mix(7, index))
            val expected = buildString {
                while (this.length < length) {
                    val candidates = READABLE_PRINTABLE.filter { character -> canContainMatch("$this$character", length) }
                    append(random.chooseWeighted(candidates, candidates.map { BigInteger.ONE }))
                }
            }
            assertThat(sampler.generateAt(index)).describedAs("index $index").isEqualTo(expected)
        }
    }

    /** Whether [prefix] can become a string of [length] characters with an `a` and, 21 places behind it, a `b`. */
    private fun canContainMatch(prefix: String, length: Int): Boolean = (0 until length - 21).any { place ->
        (place >= prefix.length || prefix[place] == 'a') && (place + 21 >= prefix.length || prefix[place + 21] == 'b')
    }

    private fun assertSameStrings(pattern: String, automaton: ReferenceAutomaton, lengths: IntRange, seed: Long) {
        val sampler = compile(pattern, seed, lengths)
        for (index in (0L until 100L) + listOf(Long.MAX_VALUE - 1, Long.MAX_VALUE)) {
            assertThat(sampler.generateAt(index))
                .describedAs("$pattern, lengths $lengths, seed $seed, index $index")
                .isEqualTo(automaton.sample(seed, index, lengths))
        }
    }

    private fun compile(pattern: String, seed: Long, lengths: IntRange): Deregex {
        val options = RegexOptions.build { selection(SelectionMode.Random(seed)) }
        return Deregex.compile(pattern, options).withLength(lengths.first, lengths.last)
    }

    private companion object {
        val LARGEST_LONG: BigInteger = Long.MAX_VALUE.toBigInteger()
        val LARGEST_WEIGHT: BigInteger = ULong.MAX_VALUE.toString().toBigInteger()

        /** Printable ASCII in the order of [CharOrdering.READABLE]. */
        val READABLE_PRINTABLE: List<Char> = Deregex.compile(".").values().map { string -> string.single() }.toList()

        fun mix(seed: Long, index: Long): Long {
            var z = seed xor (index * 0x9E3779B97F4A7C15UL.toLong())
            z = (z xor (z ushr 30)) * 0xBF58476D1CE4E5B9UL.toLong()
            z = (z xor (z ushr 27)) * 0x94D049BB133111EBUL.toLong()
            return z xor (z ushr 31)
        }

        fun <T> Random.choose(candidates: List<T>): T =
            if (candidates.size == 1) candidates.single() else candidates[nextInt(candidates.size)]

        fun Random.numberBelow(bound: Long): Long {
            if (bound and (bound - 1) == 0L) {
                return nextLong() and (bound - 1)
            }
            while (true) {
                val bits = nextLong() ushr 1
                val number = bits % bound
                if (bits.toBigInteger() - number.toBigInteger() <= LARGEST_LONG + BigInteger.ONE - bound.toBigInteger()) {
                    return number
                }
            }
        }

        fun <T> Random.chooseWeighted(candidates: List<T>, weights: List<BigInteger>): T {
            var halved = weights
            while (halved.sumOf { weight -> weight } > LARGEST_LONG) {
                halved = halved.map { weight -> (weight / BigInteger.TWO).max(BigInteger.ONE) }
            }
            val sums = halved.runningReduce { sum, weight -> sum + weight }
            val place = (nextLong().toULong().toString().toBigInteger() * sums.last()).shiftRight(64)
            return candidates[sums.indexOfFirst { sum -> sum > place }]
        }
    }
}
