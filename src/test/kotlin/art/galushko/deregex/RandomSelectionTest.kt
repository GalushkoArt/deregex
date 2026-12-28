package art.galushko.deregex

import art.galushko.deregex.testsupport.AmbiguousPatterns
import art.galushko.deregex.testsupport.ECMA_FULL
import art.galushko.deregex.testsupport.compile
import art.galushko.deregex.testsupport.isolatedCharacters
import art.galushko.deregex.testsupport.over
import art.galushko.deregex.testsupport.overUnicode
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatExceptionOfType
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.FieldSource
import org.junit.jupiter.params.provider.ValueSource
import java.util.Random
import java.util.regex.Pattern

/** Values that are chosen by a seed and an index. */
class RandomSelectionTest {
    /** Users store seeds, so these values must stay the same in every version. */
    @ParameterizedTest(name = "{0}")
    @FieldSource("KNOWN_SAMPLES")
    fun seededValuesNeverChange(sample: KnownSamples) {
        val generator = sample.generator()

        assertThat(sample.values.keys.associateWith(generator::generateAt)).isEqualTo(sample.values)
        assertThat(sample.values.values).allMatch { value -> Pattern.matches(sample.pattern, value) }
    }

    @Test
    fun seededValuesOverManySeparateRangesNeverChange() {
        val options = random(2_026L).toBuilder().dialect(RegexDialect.ECMA_262).matchMode(MatchMode.SUBSTRING)
            .customSpaceChars(isolatedCharacters(24_000, first = 0x0100)).build()
        val spaces = Deregex.compile("\\s{6}", options)
        val mixed = Deregex.compile("(\\s|a){1,6}", options)

        assertThat(listOf(0L, 1L, 1_000_000_007L).map { index -> hex(spaces.generateAt(index).take(5)) })
            .containsExactly("B934 2B76 28A6 9EC2 0242", "6102 9B1A 8F5A B33C 05E2", "6896 A1AA 1094 9968 87EC")
        assertThat(listOf(0L, 1_000_000_007L).map { index -> hex(mixed.generateAt(index).take(8)) })
            .containsExactly("B934 2AE2 28A0 9EC2 0240 2E1C 0063 0071", "6896 A18E 0FE6 9944 87B6 060A 007A 006F")
    }

    /** Follows the description of [SelectionMode.Random] step by step, with the sequential values as the source of ranks. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["[ab]{4}", "a|bb|ccc", "[a-z0-9]{4,8}", "a|b{65}", "(?:ab?){3,9}", "[ab]*", "\\d{1,3}(?:\\.\\d{1,3}){3}"])
    fun randomValueFollowsTheDocumentedAlgorithm(pattern: String) {
        val sequential = Deregex.compile(pattern)

        for (seed in listOf(0L, 42L, -1L, Long.MIN_VALUE)) {
            val generator = Deregex.compile(pattern, random(seed))
            for (index in (0L..9L) + listOf(1_000_000_007L, Long.MAX_VALUE)) {
                val expected = documentedChoice(sequential, seed, index) ?: continue
                assertThat(generator.generateAt(index)).describedAs("seed %d, index %d", seed, index).isEqualTo(expected)
            }
        }
    }

    @Test
    fun sameSeedGivesTheSameValues() {
        val first = Deregex.compile("[a-z0-9]{4,8}", random(42L)).values().take(20).toList()

        assertThat(Deregex.compile("[a-z0-9]{4,8}", random(42L)).values().take(20).toList()).isEqualTo(first)
        assertThat(Deregex.compile("[a-z0-9]{4,8}", random(99L)).values().take(20).toList()).isNotEqualTo(first)
    }

    @Test
    fun selectionModeDoesNotChangeTheCount() {
        val sequential = Deregex.compile("[a-z0-9]{4,8}")
        val random = Deregex.compile("[a-z0-9]{4,8}", random(42L))

        assertThat(random.cardinality()).isEqualTo(sequential.cardinality())
        assertThat(random.minLength to random.maxLength).isEqualTo(4 to 8)
        assertThat(random.generateNonMatching()).isEqualTo(sequential.generateNonMatching())
    }

    /** The longest random value has 64 characters more than the shortest one. */
    @Test
    fun randomLengthsStayWithinTheWindow() {
        val lastInside = Deregex.compile("a|b{65}", random(7L)).values().take(32).toList()
        val firstOutside = Deregex.compile("a|b{66}", random(7L))

        assertThat(lastInside.groupingBy { value -> value }.eachCount()).isEqualTo(mapOf("a" to 20, "b".repeat(65) to 12))
        assertThat(firstOutside.values().take(32).distinct().toList()).containsExactly("a")
        assertThat(firstOutside.withLength(66, 66).values().take(5).distinct().toList()).containsExactly("b".repeat(66))
    }

    /** More strings than a `Long` can count, or no deterministic automaton to count them with. */
    @ParameterizedTest(name = "{0}")
    @FieldSource("HUGE_PATTERNS")
    fun randomValuesOfHugePatternsMatch(pattern: HugePattern) {
        val generator = Deregex.compile(pattern.pattern, pattern.options).withLength(pattern.length, pattern.length)

        val values = generator.values().take(20).toList()

        assertThat(values).allMatch { value -> value.length == pattern.length && Pattern.matches(pattern.pattern, value) }
        assertThat(values.indices.map { index -> generator.generateAt(index.toLong()) }).isEqualTo(values)
        assertThat(values.distinct()).hasSizeGreaterThan(10)
        // Each character that ends a value has to have a chance.
        assertThat(values.map { value -> value.last() }.distinct()).hasSizeGreaterThan(1)
    }

    /** 2^64 strings start with `a`, which no count can hold, against 2^62 with `b`. */
    @Test
    fun branchesAreChosenInProportionToTheirSizes() {
        val values = Deregex.compile("(?:a[cd]{64}|b[cd]{62}ee)", random(42L)).values().take(1_000).toList()

        assertThat(values.count { value -> value.startsWith("a") }).isBetween(750, 850)
    }

    /** The low bits of `java.util.Random` repeat after 2^17 numbers, which would leave only that many strings. */
    @Test
    fun valuesOfLargeSetsDoNotRepeat() {
        val values = Deregex.compile("[ab]{64}", random(42L)).values().take(20_000).toList()

        assertThat(values.distinct()).hasSameSizeAs(values)
    }

    @Test
    fun sameRankGivesTheCharacterOfTheOrdering() {
        val readable = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        val samples = { ordering: CharOrdering ->
            Deregex.compile("[0-9A-Za-z]{20}", random(77L).toBuilder().charOrdering(ordering).build()).values().take(5).toList()
        }

        val expected = samples(CharOrdering.READABLE).map { value -> value.map { ch -> readable.toList().sorted()[readable.indexOf(ch)] }.joinToString("") }

        assertThat(samples(CharOrdering.CODE_POINT)).isEqualTo(expected)
    }

    @ParameterizedTest(name = "maxStates = {0}")
    @ValueSource(ints = [8, 16_384])
    fun emptyStringIsTheOnlyRandomValueOfAnEmptyPattern(maxStates: Int) {
        for (pattern in listOf("", "|${AmbiguousPatterns.SMALL}")) {
            val generator = Deregex.compile(pattern, random(42L).toBuilder().maxStates(maxStates).build()).withLength(0, 0)

            assertThat(generator.values().take(3).toList()).containsExactly("", "", "")
            assertThat(generator.generateAt(Long.MAX_VALUE)).isEmpty()
        }
        assertThat(Deregex.compile("a*", random(42L)).withLength(0, 1).values().take(16).toSet()).containsExactlyInAnyOrder("", "a")
    }

    @Test
    fun patternWithoutMatchesHasNoRandomValue() {
        val empty = Deregex.compile("[]", ECMA_FULL.toBuilder().selection(SelectionMode.Random(42L)).build())

        for (generator in listOf(empty, Deregex.compile("a", random(42L)).withLength(2, 5))) {
            assertThat(generator.values().toList()).isEmpty()
            assertThat(generator.generateOrNull()).isNull()
            assertThatThrownBy { generator.generateAt(0L) }.isInstanceOf(UnsatisfiablePatternException::class.java)
        }
    }

    @Test
    fun negativeIndexIsRejected() {
        assertThatExceptionOfType(IndexOutOfBoundsException::class.java)
            .isThrownBy { Deregex.compile("[ab]{63}", random(42L)).generateAt(-1L) }
            .withMessage("Index must be non-negative, was -1")
    }

    @Test
    fun valuesAreTheSamplesOfEachIndexAndHaveNoEnd() {
        val generator = Deregex.compile("[ab]", random(99L))
        val first = generator.values().iterator()
        val second = generator.values().iterator()

        val values = List(100) { first.next() }

        assertThat(List(100) { second.next() }).isEqualTo(values)
        assertThat(List(100) { index -> generator.generateAt(index.toLong()) }).isEqualTo(values)
        assertThat(first.hasNext()).isTrue()
        assertThat(generator.generate()).isEqualTo(values.first())
    }

    /** [values] by index that [pattern] has with seed 42. */
    class KnownSamples(
        val pattern: String,
        val values: Map<Long, String>,
        private val length: Int? = null,
        private val configure: RegexOptionsBuilder.() -> Unit = {},
    ) {
        fun generator(): Deregex = compile(pattern) {
            selection(SelectionMode.Random(42L))
            configure()
        }.withLength(length, length)

        override fun toString(): String = pattern
    }

    data class HugePattern(val pattern: String, val length: Int, val options: RegexOptions) {
        override fun toString(): String = "$pattern of $length, maxStates = ${options.maxStates}"
    }

    private companion object {
        fun random(seed: Long): RegexOptions = RegexOptions.builder().selection(SelectionMode.Random(seed)).build()

        fun hex(value: String): String = value.map { ch -> "%04X".format(ch.code) }.joinToString(" ")

        /** `null` if the strings of the chosen length do not fit a `Long`, for which the algorithm has another step. */
        fun documentedChoice(sequential: Deregex, seed: Long, index: Long): String? {
            val random = Random(splitMix64(seed xor index * 0x9E3779B97F4A7C15uL.toLong()))
            val shortest = requireNotNull(sequential.minLength)
            val lengths = (shortest..minOf(requireNotNull(sequential.maxLength), shortest + 64))
                .map { length -> sequential.withLength(length, length) }
                .filter { view -> view.minLength != null }
            val view = if (lengths.size == 1) lengths.single() else lengths[random.nextInt(lengths.size)]
            return view.cardinality().exactLongOrNull()?.let { count -> view.generateAt(random.nextLong(count)) }
        }

        fun splitMix64(value: Long): Long {
            val first = (value xor (value ushr 30)) * 0xBF58476D1CE4E5B9uL.toLong()
            val second = (first xor (first ushr 27)) * 0x94D049BB133111EBuL.toLong()
            return second xor (second ushr 31)
        }

        @JvmField
        val KNOWN_SAMPLES: List<KnownSamples> = listOf(
            KnownSamples("[ab]{4}", mapOf(0L to "baba", 1L to "bbba", 2L to "abaa", Long.MAX_VALUE to "baaa")),
            KnownSamples("a|bb|ccc", mapOf(0L to "a", 1L to "ccc", 2L to "a", 4L to "bb", Long.MAX_VALUE to "a")),
            KnownSamples(
                "[ab]{64}",
                mapOf(
                    0L to "aaaabbbbbbbaabaabbaaaaaabbaabaababbaaaabbabbabaabbbaabbbabaaabaa",
                    1L to "abbbbbbabababbaaabaaababbbbaabbabaabbbaaaaaaaaababbaaabaaabaabba",
                    2L to "baabaabbabababbabaaaaabbabaaaabaaaaaabaaaaaababbbaaabbaaabbaaaba",
                ),
            ),
            KnownSamples(
                "(?:a[ab]{64}a|b[ab]{64}b)",
                mapOf(
                    0L to "aaaabbbbbbbaabaabbaaaaaabbaabaababbaaaabbabbabaabbbaabbbabaaabaaba",
                    1L to "abbbbbbabababbaaabaaababbbbaabbabaabbbaaaaaaaaababbaaabaaabaabbaba",
                    2L to "baabaabbabababbabaaaaabbabaaaabaaaaaabaaaaaababbbaaabbaaabbaaababb",
                ),
            ),
            KnownSamples(AmbiguousPatterns.SMALL, mapOf(0L to "aaaabbb", 1L to "abbbbbb", 2L to "aaabaab"), length = 7) { maxStates(8) },
        )

        @JvmField
        val HUGE_PATTERNS: List<HugePattern> = listOf(
            HugePattern("[a-z]{30}", 30, random(55L)),
            HugePattern("[a-z]{40}(?:00|11|22|33|44|55)", 42, random(7L)),
            HugePattern("(?:[ab]{64}a|[ab]{64}b)", 65, random(19L)),
            // One string of 64 characters starts with `c`, against 2^62 for each other character. Its weight must not become zero.
            HugePattern("(?:a[ab]{62}a|b[ab]{62}b|c{64})", 64, random(101L)),
            HugePattern("[\\x{1F600}-\\x{1F601}]{64}", 128, random(33L).overUnicode()),
            // An odd length needs an odd number of characters with one UTF-16 unit.
            HugePattern("(?:[ab]|\\x{1F600})*", 95, random(12L).overUnicode()),
            HugePattern(AmbiguousPatterns.HUGE, 40, random(88L).over("ab").toBuilder().maxStates(64).build()),
            HugePattern("(?:[a-z]*a[a-z]{6}|a[a-z]*)", 7, random(55L).toBuilder().maxStates(8).build()),
            HugePattern(
                "(?:[\\x{1F600}-\\x{1F603}]*\\x{1F600}[\\x{1F600}-\\x{1F603}]{5}|\\x{1F600}[\\x{1F600}-\\x{1F603}]*)",
                12,
                random(66L).overUnicode().toBuilder().maxStates(8).build(),
            ),
        )
    }
}
