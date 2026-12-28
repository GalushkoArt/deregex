package art.galushko.deregex

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource

/** Settings of a generator, their defaults, and their checks. */
class RegexOptionsTest {
    @Test
    fun defaultsAreTheDocumentedOnes() {
        assertThat(RegexOptions.DEFAULT).isEqualTo(documentedDefaults(RegexDialect.JAVA, MatchMode.FULL))
        assertThat(RegexOptions.builder().build()).isEqualTo(RegexOptions.DEFAULT)
        assertThat(RegexOptions.build {}).isEqualTo(RegexOptions.DEFAULT)
        assertThat(RegexOptions.DEFAULT.customSpaceChars).isNull()
    }

    @Test
    fun ecmaPresetMatchesSubstrings() {
        assertThat(RegexOptions.ECMA_262).isEqualTo(documentedDefaults(RegexDialect.ECMA_262, MatchMode.SUBSTRING))
        assertThat(RegexOptions.ecma262Builder().build()).isEqualTo(RegexOptions.ECMA_262)
    }

    @Test
    fun matchModeFollowsTheDialectUntilItIsSet() {
        val modeOf = { configure: RegexOptionsBuilder.() -> Unit -> RegexOptions.build(configure).matchMode }

        assertThat(modeOf { dialect(RegexDialect.ECMA_262) }).isEqualTo(MatchMode.SUBSTRING)
        assertThat(modeOf { dialect(RegexDialect.ECMA_262).dialect(RegexDialect.JAVA) }).isEqualTo(MatchMode.FULL)
        assertThat(modeOf { matchMode(MatchMode.FULL).dialect(RegexDialect.ECMA_262) }).isEqualTo(MatchMode.FULL)
        assertThat(modeOf { dialect(RegexDialect.ECMA_262).matchMode(MatchMode.FULL) }).isEqualTo(MatchMode.FULL)
    }

    /** Options that are built already have a match mode, so a change of the dialect must not replace it. */
    @Test
    fun toBuilderKeepsAnExplicitMatchMode() {
        val changedDialect = RegexOptions.DEFAULT.toBuilder().dialect(RegexDialect.ECMA_262)

        assertThat(changedDialect.build().matchMode).isEqualTo(MatchMode.FULL)
        assertThat(changedDialect.matchMode(MatchMode.SUBSTRING).build()).isEqualTo(RegexOptions.ECMA_262)
    }

    @Test
    fun equalSettingsMakeEqualOptions() {
        val options = customOptions("0123456789")
        val sameOptions = customOptions("9876543210")

        assertThat(sameOptions).isEqualTo(options).hasSameHashCodeAs(options)
        assertThat(options.toBuilder().build()).isEqualTo(options)
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Change::class)
    fun eachSettingMakesADifference(change: Change) {
        val options = customOptions("0123456789")
        val changed = options.toBuilder().also(change.apply).build()

        assertThat(changed).isNotEqualTo(options)
        assertThat(changed.toString()).isNotEqualTo(options.toString())
    }

    @Test
    fun textNamesEverySetting() {
        assertThat(RegexOptions.DEFAULT).hasToString(
            "RegexOptions(dialect=JAVA, matchMode=FULL, charUniverse=CharUniverse(size=95), charOrdering=READABLE, selection=Sequential, " +
                "customSpaceChars=null, maxPatternLength=16384, maxOutputLength=10000, maxStates=16384)",
        )
        assertThat(RegexOptions.build { customSpaceChars(" \t") }.toString()).contains("customSpaceChars= \t,")
    }

    @Test
    fun limitsAcceptTheirBounds() {
        val smallest = RegexOptions.builder().maxPatternLength(1).maxOutputLength(0).maxStates(1).build()
        val largest = RegexOptions.builder().maxPatternLength(1_048_576).maxOutputLength(1_000_000).maxStates(1_000_000).build()

        assertThat(listOf(smallest.maxPatternLength, smallest.maxOutputLength, smallest.maxStates)).containsExactly(1, 0, 1)
        assertThat(listOf(largest.maxPatternLength, largest.maxOutputLength, largest.maxStates))
            .containsExactly(1_048_576, 1_000_000, 1_000_000)
            .containsExactly(RegexOptions.MAX_ALLOWED_PATTERN_LENGTH, RegexOptions.MAX_ALLOWED_OUTPUT_LENGTH, RegexOptions.MAX_ALLOWED_STATES)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidSettings")
    fun invalidValuesAreRejected(message: String, configure: (RegexOptionsBuilder) -> Unit) {
        assertThatThrownBy { RegexOptions.builder().also(configure).build() }
            .isExactlyInstanceOf(IllegalArgumentException::class.java)
            .hasMessage(message)
    }

    @Test
    fun customSpaceCharactersReplaceTheDefaultOnes() {
        val spaces = " \uD83D\uDE00"
        val options = RegexOptions.builder().customSpaceChars(spaces).build()

        assertThat(options.customSpaceChars).isEqualTo(spaces)
        assertThat(Deregex.compile("\\s", options).values().toList()).containsExactly(" ", "\uD83D\uDE00")
        assertThat(Deregex.compile("\\s", options.toBuilder().customSpaceChars(null).build()).values().toList())
            .containsExactlyInAnyOrder(" ", "\t", "\n", "\u000B", "\u000C", "\r")
    }

    @Test
    fun millionsOfRepeatedSpaceCharactersAreAccepted() {
        val options = RegexOptions.builder().customSpaceChars("_".repeat(12 * 1_048_576)).build()

        assertThat(Deregex.compile("\\s", options).values().toList()).containsExactly("_")
    }

    enum class Change(val apply: (RegexOptionsBuilder) -> Unit) {
        DIALECT({ builder -> builder.dialect(RegexDialect.JAVA) }),
        MATCH_MODE({ builder -> builder.matchMode(MatchMode.SUBSTRING) }),
        UNIVERSE({ builder -> builder.charUniverse(CharUniverse.UNICODE) }),
        ORDERING({ builder -> builder.charOrdering(CharOrdering.READABLE) }),
        SEED({ builder -> builder.selection(SelectionMode.Random(99L)) }),
        SELECTION({ builder -> builder.selection(SelectionMode.Sequential) }),
        SPACES({ builder -> builder.customSpaceChars("\t") }),
        PATTERN_LENGTH({ builder -> builder.maxPatternLength(2_049) }),
        OUTPUT_LENGTH({ builder -> builder.maxOutputLength(513) }),
        STATES({ builder -> builder.maxStates(4_097) }),
    }

    private companion object {
        fun customOptions(universe: String): RegexOptions = RegexOptions.build {
            dialect(RegexDialect.ECMA_262)
            matchMode(MatchMode.FULL)
            charUniverse(CharUniverse.ofChars(universe))
            charOrdering(CharOrdering.CODE_POINT)
            selection(SelectionMode.Random(12_345L))
            customSpaceChars(" \t")
            maxPatternLength(2_048)
            maxOutputLength(512)
            maxStates(4_096)
        }

        fun documentedDefaults(dialect: RegexDialect, matchMode: MatchMode): RegexOptions = RegexOptions.builder()
            .dialect(dialect)
            .matchMode(matchMode)
            .charUniverse(CharUniverse.ASCII_PRINTABLE)
            .charOrdering(CharOrdering.READABLE)
            .selection(SelectionMode.Sequential)
            .customSpaceChars(null)
            .maxPatternLength(16_384)
            .maxOutputLength(10_000)
            .maxStates(16_384)
            .build()

        @JvmStatic
        fun invalidSettings(): List<Arguments> {
            val invalid = { message: String, configure: (RegexOptionsBuilder) -> Unit -> arguments(message, configure) }
            return listOf(
                invalid("maxPatternLength must be in 1..1048576, was 0") { builder -> builder.maxPatternLength(0) },
                invalid("maxPatternLength must be in 1..1048576, was -5") { builder -> builder.maxPatternLength(-5) },
                invalid("maxPatternLength must be in 1..1048576, was 1048577") { builder -> builder.maxPatternLength(1_048_577) },
                invalid("maxOutputLength must be in 0..1000000, was -1") { builder -> builder.maxOutputLength(-1) },
                invalid("maxOutputLength must be in 0..1000000, was 1000001") { builder -> builder.maxOutputLength(1_000_001) },
                invalid("maxStates must be in 1..1000000, was 0") { builder -> builder.maxStates(0) },
                invalid("maxStates must be in 1..1000000, was 1000001") { builder -> builder.maxStates(1_000_001) },
                invalid("customSpaceChars must not be empty when specified") { builder -> builder.customSpaceChars("") },
                invalid("customSpaceChars contains an unpaired high surrogate at index 1") { builder -> builder.customSpaceChars(" \uD800") },
                invalid("customSpaceChars contains an unpaired low surrogate at index 0") { builder -> builder.customSpaceChars("\uDC00 ") },
            )
        }
    }
}
