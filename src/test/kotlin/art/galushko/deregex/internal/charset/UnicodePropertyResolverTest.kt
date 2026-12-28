package art.galushko.deregex.internal.charset

import art.galushko.deregex.internal.charset.CodePointRangeSet.Companion.ofChars
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class UnicodePropertyResolverTest {
    /** The names of the properties whose characters were computed, in order. */
    private val computed: MutableList<String> = mutableListOf()

    @Test
    fun computesAPropertyOnlyOnce() {
        val resolver = UnicodePropertyResolver(maxEntries = 2, maxIntervals = 10)

        assertThat(resolver.resolve(property("a", ranges = 2))).isEqualTo(ofChars("ac")).isSameAs(resolver.resolve(property("a", ranges = 2)))
        assertThat(computed).containsExactly("a")
    }

    @Test
    fun dropsWhatWasNotUsedForTheLongestTime() {
        val resolver = UnicodePropertyResolver(maxEntries = 2, maxIntervals = 10)
        for (name in listOf("a", "b", "a", "c", "a", "b")) {
            resolver.resolve(property(name, ranges = 1))
        }

        // "c" replaced "b", because "a" was used after it.
        assertThat(computed).containsExactly("a", "b", "c", "b")
        assertThat(resolver.entryCount).isEqualTo(2)
    }

    @Test
    fun dropsAsManyEntriesAsTheRangesOfANewOneNeed() {
        val resolver = UnicodePropertyResolver(maxEntries = 10, maxIntervals = 10)
        resolver.resolve(property("a", ranges = 4))
        resolver.resolve(property("b", ranges = 4))
        resolver.resolve(property("c", ranges = 1))
        assertThat(resolver.intervalCount).isEqualTo(9)

        resolver.resolve(property("d", ranges = 8))

        assertThat(resolver.entryCount).isEqualTo(2)
        assertThat(resolver.intervalCount).isEqualTo(9)
        resolver.resolve(property("c", ranges = 1))
        assertThat(computed).containsExactly("a", "b", "c", "d")
    }

    @Test
    fun doesNotKeepASetThatIsLargerThanTheCache() {
        val resolver = UnicodePropertyResolver(maxEntries = 10, maxIntervals = 3)
        resolver.resolve(property("small", ranges = 3))

        assertThat(resolver.resolve(property("large", ranges = 4)).intervalCount).isEqualTo(4)

        assertThat(resolver.entryCount).isEqualTo(1)
        assertThat(resolver.intervalCount).isEqualTo(3)
    }

    @Test
    fun keepsNothingWithoutEntries() {
        val resolver = UnicodePropertyResolver(maxEntries = 0, maxIntervals = 10)

        repeat(2) { resolver.resolve(property("a", ranges = 1)) }

        assertThat(computed).containsExactly("a", "a")
        assertThat(resolver.entryCount).isZero()
    }

    /** A property with the given number of ranges, which are single characters. */
    private fun property(name: String, ranges: Int): UnicodeProperty = UnicodeProperty(name) {
        computed += name
        ofChars("acegikmoqsuwy".take(ranges))
    }
}
