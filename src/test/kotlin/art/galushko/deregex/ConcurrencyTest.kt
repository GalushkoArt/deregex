package art.galushko.deregex

import art.galushko.deregex.testsupport.TestThreads
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.RepeatedTest
import java.math.BigInteger

/** Threads share a generator without locks. Each repetition uses a new one, whose first use is a race. */
class ConcurrencyTest {
    @RepeatedTest(REPETITIONS)
    fun threadsSeeTheSameValues() {
        val pattern = "^[A-Z]{2}-[0-9]{3}(?:-[a-z]{2})?$"
        val use = { generator: Deregex ->
            listOf(
                generator.generateNonMatching(),
                generator.generate(),
                generator.generateAt(10L),
                generator.values().take(15).toList(),
                generator.withLength(6, 6).generate(),
            )
        }

        assertAllThreadsGet(use(Deregex.compile(pattern)), Deregex.compile(pattern), use)
    }

    @RepeatedTest(REPETITIONS)
    fun threadsSeeTheSameRandomValues() {
        val pattern = "^[a-z0-9]{6,10}$"
        val options = RegexOptions.builder().selection(SelectionMode.Random(2_026L)).build()
        val use = { generator: Deregex ->
            generator.values().take(20).toList() + List(20) { index -> generator.generateAt(index.toLong()) } + generator.generateNonMatching()
        }

        assertAllThreadsGet(use(Deregex.compile(pattern, options)), Deregex.compile(pattern, options), use)
    }

    @RepeatedTest(REPETITIONS)
    fun threadsSeeTheSameCount() {
        val generator = Deregex.compile("^[a-z0-9]{1,6}$")
        val expected = Cardinality.Exact((1..6).map { length -> BigInteger.valueOf(36L).pow(length) }.reduce(BigInteger::add))

        assertAllThreadsGet(expected, generator, Deregex::cardinality)
        assertThat(generator.cardinality()).isSameAs(generator.cardinality())
    }

    private fun <T> assertAllThreadsGet(expected: T, generator: Deregex, use: (Deregex) -> T) {
        assertThat(TestThreads.race(THREADS) { use(generator) }).isEqualTo(List(THREADS) { expected })
    }

    private companion object {
        const val REPETITIONS: Int = 5
        const val THREADS: Int = 8
    }
}
