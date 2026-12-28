package art.galushko.deregex

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.math.BigInteger
import java.nio.file.Path
import kotlin.io.path.readLines

/** The results that README.md and the pages in docs show for their examples. */
class DocumentationExamplesTest {
    @Test
    fun readmeIntroduction() {
        val code = Deregex.compile("[A-Z]{2}-[0-9]{4}")

        assertThat(code.generate()).isEqualTo("AA-0000")
        assertThat(code.generateAt(1_234_567)).isEqualTo("ET-4567")
        assertThat(code.values().take(3).toList()).containsExactly("AA-0000", "AA-0001", "AA-0002")
        assertThat(code.generateNonMatching()).isEqualTo("aaaaaaa")
        assertThat(code.cardinality().toString()).isEqualTo("Exact(count=6760000)")
    }

    @Test
    fun readmeStrings() {
        val word = Deregex.compile("(?:foo|ba[rz]){1,3}")

        assertThat(word.minLength).isEqualTo(3)
        assertThat(word.maxLength).isEqualTo(9)
        assertThat(word.withLength(min = 4).generate()).isEqualTo("barbar")
        assertThat(word.values().filter { "foo" in it }.take(10).toList()).hasSize(10).allMatch { "foo" in it }
        assertThat(word.cardinality().exactLongOrNull()).isEqualTo(39L)
    }

    @Test
    fun readmeStringsThatDoNotMatch() {
        assertThat(Deregex.compile("\\d+").generateNonMatching()).isEqualTo("a")
        assertThat(Deregex.compile("[\\s\\S]*").generateNonMatchingOrNull()).isNull()
    }

    /** The ranges of the table, one after the other, are all characters in the order in which they are generated. */
    @Test
    fun orderPage() {
        val row = Regex("^\\| `U\\+(\\p{XDigit}+)` \\| `U\\+(\\p{XDigit}+)` \\|")
        val documented = Path.of("docs/order.md").readLines().mapNotNull(row::find).flatMap { match ->
            val (first, last) = match.destructured
            first.toInt(16)..last.toInt(16)
        }
        // Characters with one and two units have different lengths alone, so each of them gets a string of two units here.
        val generated = Deregex.compile("[\\x00-\\uFFFF]a|[\\x{10000}-\\x{10FFFF}]").values().map { string -> string.codePointAt(0) }.toList()

        assertThat(generated == documented).isTrue()
        assertThat(generated).hasSize(0x110000 - 0x800)
    }

    @Test
    fun howItWorks() {
        val example = Deregex.compile("(?:ab|a[bc])\\d{1,2}")

        assertThat(example.minLength).isEqualTo(3)
        assertThat(example.maxLength).isEqualTo(4)
        assertThat(example.cardinality()).isEqualTo(Cardinality.Exact(BigInteger.valueOf(220L)))
        assertThat(example.generateAt(123)).isEqualTo("ac03")
        assertThat(example.generateNonMatching()).isEqualTo("aaa")
    }

    @Test
    fun howItWorksWithoutCounts() {
        val ambiguous = Deregex.compile(".*a.{20}b.*")

        assertThat(ambiguous.cardinality()).isEqualTo(Cardinality.Unknown(CardinalityUnknownReason.STATE_LIMIT_EXCEEDED))
        assertThat(ambiguous.generate()).hasSize(22)
    }
}
