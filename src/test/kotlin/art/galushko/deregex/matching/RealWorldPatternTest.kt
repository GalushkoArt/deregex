package art.galushko.deregex.matching

import art.galushko.deregex.Cardinality
import art.galushko.deregex.Deregex
import art.galushko.deregex.testsupport.BOTH_DIALECTS
import art.galushko.deregex.testsupport.ECMA_FULL
import art.galushko.deregex.testsupport.PatternOracle
import art.galushko.deregex.testsupport.assertGenerates
import art.galushko.deregex.testsupport.escaped
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigInteger

/** Patterns as people write them to validate common formats. */
class RealWorldPatternTest {
    @ParameterizedTest(name = "{0}")
    @MethodSource("formats")
    fun formatGeneratesItsFirstValues(name: String, pattern: String, firstValues: List<String>) {
        val generator = Deregex.compile(pattern)

        assertThat(generator.values().take(firstValues.size).toList()).describedAs(name).isEqualTo(firstValues)
        firstValues.forEach { value -> PatternOracle.assertMatches(pattern, value) }
        PatternOracle.assertDoesNotMatch(pattern, generator.generateNonMatching())
    }

    @Test
    fun resourceNameWithManyParts() {
        val pattern = "^urn:app:secret-manager:[a-z]{2}-[a-z]+-[0-9]:[0-9]{12}:secret:[A-Za-z0-9/_+=.@-]{1,512}-[A-Za-z0-9]{6}$"
        val generator = Deregex.compile(pattern)
        val shortest = generator.withLength(58, 58)

        assertThat(generator.minLength).isEqualTo(58)
        assertThat(generator.cardinality()).isEqualTo(Cardinality.ExceedsLimit(minBitLength = 4_097))
        assertThat(generator.values().take(5).toList())
            .isEqualTo(('a'..'e').map { ch -> "urn:app:secret-manager:aa-a-0:000000000000:secret:a-aaaaa$ch" })
        // Three letters, 13 digits, one of 69 characters, and six letters or digits.
        assertThat(shortest.cardinality()).isEqualTo(Cardinality.Exact(26.power(3) * 10.power(13) * 69.power(1) * 62.power(6)))
        PatternOracle.assertDoesNotMatch(pattern, generator.generateNonMatching())
    }

    @Test
    fun nonMatchingValueOfALabel() {
        assertThat(Deregex.compile("^[\\p{L}\\p{N}_.:/=+\\-@]{1,128}$").generateNonMatching()).isEqualTo("!")
    }

    /** All visible characters match, so the first one that XML forbids is left. */
    @Test
    fun nonMatchingValueOfXmlText() {
        assertThat(escaped(Deregex.compile("^[$XML_CHARACTERS]{1,64}$").generateNonMatching())).isEqualTo(escaped("\uFFFE"))
    }

    @Test
    fun hostNameLabel() {
        val pattern = "^(?!-)(?!.*--)[a-z0-9-]{1,63}(?<!-)$"

        for (options in BOTH_DIALECTS) {
            val generator = Deregex.compile(pattern, options)
            val values = generator.values().take(3_000).toList()

            assertThat(values).allMatch { value -> !value.startsWith("-") && !value.endsWith("-") && "--" !in value }.contains("a", "a-a")
            // The order of the lookaheads makes no difference.
            assertThat(Deregex.compile("^(?!.*--)(?!-)[a-z0-9-]{1,63}(?<!-)$", options).values().take(3_000).toList()).isEqualTo(values)
            PatternOracle.assertDoesNotMatch(pattern, generator.generateNonMatching())
        }
        assertThat(Deregex.compile("^(?!-)[a-z0-9-]{3,63}(?<!-)$", ECMA_FULL).generate()).isEqualTo("aaa")
    }

    @Test
    fun hostNameWithATotalLength() {
        val pattern = "^(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}$"

        for (options in BOTH_DIALECTS) {
            val generator = Deregex.compile(pattern, options)
            val longest = generator.withLength(253, 253).generate()

            assertThat(listOf(generator.minLength, generator.maxLength)).containsExactly(4, 253)
            assertThat(generator.values().take(5).toList()).containsExactly("a.aa", "a.ab", "a.ac", "a.ad", "a.ae")
            assertThat(longest).hasSize(253)
            PatternOracle.assertMatches(pattern, longest)
            assertThat(generator.withLength(254, 254).generateOrNull()).isNull()
            assertThat(generator.withLength(254, 254).generateNonMatching()).isEqualTo("a".repeat(254))
            PatternOracle.assertDoesNotMatch(pattern, generator.generateNonMatching())
        }
    }

    @Test
    fun choiceOfWords() {
        assertGenerates("^(?:red|green|blue)$", "red", "blue", "green")
    }

    companion object {
        private const val XML_CHARACTERS: String = "\\t\\n\\r\\u0020-\\uD7FF\\uE000-\\uFFFD\\uD800\\uDC00-\\uDBFF\\uDFFF"

        private fun Int.power(exponent: Int): BigInteger = BigInteger.valueOf(toLong()).pow(exponent)

        private fun letters(prefix: String): List<String> = ('a'..'e').map { ch -> "$prefix$ch" }

        private fun digits(prefix: String, first: Int = 0, suffix: String = ""): List<String> =
            (first until first + 5).map { digit -> "$prefix$digit$suffix" }

        @JvmStatic
        fun formats(): List<Arguments> = identifiers() + datesAndNumbers() + addresses() + resourceNames()

        private fun identifiers(): List<Arguments> {
            val hexGroups = "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"
            val preRelease = "(?:[A-Za-z-][0-9A-Za-z-]*|[0-9]+[A-Za-z-][0-9A-Za-z-]*|[1-9][0-9]*|0)"

            return listOf(
                arguments("UUID", "^$hexGroups$", letters("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa")),
                arguments(
                    "UUID version 4",
                    "^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$",
                    letters("aaaaaaaa-aaaa-4aaa-aaaa-aaaaaaaaaaa"),
                ),
                arguments(
                    "semantic version",
                    "^(?:0|[1-9][0-9]*)(?:\\.(?:0|[1-9][0-9]*)){2}(?:-$preRelease(?:\\.$preRelease)*)?(?:\\+[0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*)?$",
                    digits("0.0."),
                ),
                arguments("SHA-256 digest", "^[0-9a-f]{64}$", letters("a".repeat(63))),
                arguments("JSON web token", "^[A-Za-z0-9_-]{1,64}\\.[A-Za-z0-9_-]{1,64}\\.[A-Za-z0-9_-]{1,64}$", letters("a.a.")),
                arguments(
                    "password",
                    "^(?=.*[a-z])(?=.*[A-Z])(?=.*[0-9])(?=.*[@!$%^&*])[A-Za-z0-9@!$%^&*]{8,20}$",
                    listOf("aaaaaA0!", "aaaaaA0$", "aaaaaA0%", "aaaaaA0&", "aaaaaA0*"),
                ),
                arguments("label", "^[\\p{L}\\p{N}_.:/=+\\-@]{1,128}$", letters("")),
                arguments("XML text", "^[$XML_CHARACTERS]{1,64}$", letters("")),
            )
        }

        private fun datesAndNumbers(): List<Arguments> {
            val date = "[0-9]{4}-(?:0[1-9]|1[0-2])-(?:0[1-9]|[12][0-9]|3[01])"

            return listOf(
                arguments("ISO 8601 date", "^$date$", digits("0000-01-0", first = 1)),
                arguments("ISO 8601 time stamp", "^${date}T(?:[01][0-9]|2[0-3]):[0-5][0-9]:[0-5][0-9]Z$", digits("0000-01-01T00:00:0", suffix = "Z")),
                arguments("phone number", "^\\+[1-9][0-9]{1,14}$", digits("+1")),
                arguments("ZIP code", "^[0-9]{5}(?:-[0-9]{4})?$", digits("0000")),
            )
        }

        private fun addresses(): List<Arguments> {
            val byte = "(?:25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9]?[0-9])"

            return listOf(
                arguments("IPv4 address", "^(?:$byte\\.){3}$byte$", digits("0.0.0.")),
                arguments("IPv6 address", "^(?:[0-9a-fA-F]{1,4}:){7}[0-9a-fA-F]{1,4}$", letters("a:a:a:a:a:a:a:")),
                arguments("email address", "^[a-zA-Z0-9._%+-]{1,64}@[a-zA-Z0-9-]{1,63}(?:\\.[a-zA-Z0-9-]{1,63})*\\.[a-zA-Z]{2,24}$", letters("a@a.a")),
                arguments("URL", "^https?://[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\\.[a-z]{2,16})+(?:/[a-zA-Z0-9._~/-]*)?$", letters("http://a.a")),
                arguments("DNS label", "^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$", letters("")),
                arguments("bucket name", "^(?!.*--)[a-z0-9][a-z0-9-]{1,61}(?<!-)[a-z0-9]$", letters("aa")),
            )
        }

        /** Long names of cloud resources, with many parts in a row and characters that also mean something in a pattern. */
        private fun resourceNames(): List<Arguments> {
            val prefix = "^urn:app(?:-[a-z]+)*"
            val region = "[a-z]{2}-[a-z]+-[0-9]:[0-9]{12}"
            val hexGroups = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"

            return listOf(
                arguments("function", "$prefix:compute:$region:function:[a-zA-Z0-9-_]{1,64}$", letters("urn:app:compute:aa-a-0:000000000000:function:")),
                arguments(
                    "role with a path",
                    "$prefix:auth::[0-9]{12}:role/(?:[a-zA-Z0-9+=,.@_-]+/)*[a-zA-Z0-9+=,.@_-]{1,64}$",
                    letters("urn:app:auth::000000000000:role/"),
                ),
                arguments("key", "$prefix:keys:$region:key/$hexGroups$", letters("urn:app:keys:aa-a-0:000000000000:key/aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaa")),
                arguments("stored object", "$prefix:files:::[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]/[^\\r\\n]{1,128}$", letters("urn:app:files:::aaa/")),
                arguments("workflow", "$prefix:states:$region:stateMachine:[a-zA-Z0-9_-]{1,80}$", letters("urn:app:states:aa-a-0:000000000000:stateMachine:")),
                arguments("any resource", "$prefix:[a-z0-9-]+:[a-z0-9-]*:[0-9]{0,12}:[a-zA-Z0-9:/_+=,.@-]{1,256}$", letters("urn:app:a:::")),
                arguments("table", "$prefix:tables:$region:table/[a-zA-Z0-9_.-]{3,255}$", letters("urn:app:tables:aa-a-0:000000000000:table/aa")),
                arguments("queue", "$prefix:queues:$region:[a-zA-Z0-9_-]{1,80}(?:\\.fifo)?$", letters("urn:app:queues:aa-a-0:000000000000:")),
            )
        }
    }
}
