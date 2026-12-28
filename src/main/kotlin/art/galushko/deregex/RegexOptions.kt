package art.galushko.deregex

import art.galushko.deregex.internal.charset.CodePointRangeSet
import java.util.Objects

/**
 * Options of [Deregex.compile]. Instances never change, and two instances with equal values are equal.
 *
 * ```kotlin
 * val options = RegexOptions.build {
 *     charUniverse(CharUniverse.LATIN_1_PRINTABLE)
 *     maxOutputLength(200)
 * }
 * ```
 *
 * Java callers use `RegexOptions.builder()...build()`.
 */
public class RegexOptions private constructor(builder: RegexOptionsBuilder) {
    /** Syntax of the pattern. The default is [RegexDialect.JAVA]. */
    public val dialect: RegexDialect = builder.dialect

    /**
     * Whether the whole string or a part of it has to match. The default is [MatchMode.FULL] for [RegexDialect.JAVA] and
     * [MatchMode.SUBSTRING] for [RegexDialect.ECMA_262].
     */
    public val matchMode: MatchMode = builder.matchMode

    /** Characters to generate for `.`, `[^a]` and other open classes. The default is [CharUniverse.ASCII_PRINTABLE]. */
    public val charUniverse: CharUniverse = builder.charUniverse

    /** Order of characters in the sequence of strings. The default is [CharOrdering.READABLE]. */
    public val charOrdering: CharOrdering = builder.charOrdering

    /** How an index selects a string. The default is [SelectionMode.Sequential]. */
    public val selection: SelectionMode = builder.selection

    /**
     * Characters that `\s` matches, or `null` for the characters of the dialect, which is the default. This is the only
     * option that changes what a pattern means, so the original engine may reject the generated strings.
     */
    public val customSpaceChars: String? = builder.customSpaceChars

    /** Longest accepted pattern in UTF-16 code units. The default is [DEFAULT_MAX_PATTERN_LENGTH]. */
    public val maxPatternLength: Int = builder.maxPatternLength

    /**
     * Longest string to generate in UTF-16 code units. The default is [DEFAULT_MAX_OUTPUT_LENGTH].
     *
     * It also bounds patterns that match strings of any length, such as `a*`.
     */
    public val maxOutputLength: Int = builder.maxOutputLength

    /**
     * Largest deterministic automaton to build, in states. The default is [DEFAULT_MAX_STATES].
     *
     * The limits on work grow and shrink with it. Raise it if [RegexLimitExceededException] or
     * [Cardinality.Unknown] stops a pattern that you trust. Lower it for patterns that you do not trust.
     */
    public val maxStates: Int = builder.maxStates

    @get:JvmSynthetic
    internal val customSpace: CodePointRangeSet? = customSpaceChars?.let { chars ->
        require(chars.isNotEmpty()) { "customSpaceChars must not be empty when specified" }
        CodePointRangeSet.ofChars(chars, name = "customSpaceChars")
    }

    init {
        require(maxPatternLength in 1..MAX_ALLOWED_PATTERN_LENGTH) {
            "maxPatternLength must be in 1..$MAX_ALLOWED_PATTERN_LENGTH, was $maxPatternLength"
        }
        require(maxOutputLength in 0..MAX_ALLOWED_OUTPUT_LENGTH) {
            "maxOutputLength must be in 0..$MAX_ALLOWED_OUTPUT_LENGTH, was $maxOutputLength"
        }
        require(maxStates in 1..MAX_ALLOWED_STATES) {
            "maxStates must be in 1..$MAX_ALLOWED_STATES, was $maxStates"
        }
    }

    @JvmSynthetic
    internal fun estimatedPayloadBytes(): Long {
        val spaceStringBytes = (customSpaceChars?.length?.toLong() ?: 0L) * CHAR_BYTES
        val spaceRangeBytes = customSpace?.retainedBytes ?: 0L
        return spaceStringBytes + spaceRangeBytes + charUniverse.codePoints.retainedBytes
    }

    /** Returns a builder that starts with these options. It keeps [matchMode] when only the dialect is changed. */
    public fun toBuilder(): RegexOptionsBuilder = RegexOptionsBuilder.create(dialect)
        .matchMode(matchMode)
        .charUniverse(charUniverse)
        .charOrdering(charOrdering)
        .selection(selection)
        .customSpaceChars(customSpaceChars)
        .maxPatternLength(maxPatternLength)
        .maxOutputLength(maxOutputLength)
        .maxStates(maxStates)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RegexOptions) return false
        return dialect == other.dialect &&
            matchMode == other.matchMode &&
            charUniverse == other.charUniverse &&
            charOrdering == other.charOrdering &&
            selection == other.selection &&
            customSpaceChars == other.customSpaceChars &&
            maxPatternLength == other.maxPatternLength &&
            maxOutputLength == other.maxOutputLength &&
            maxStates == other.maxStates
    }

    override fun hashCode(): Int = Objects.hash(
        dialect,
        matchMode,
        charUniverse,
        charOrdering,
        selection,
        customSpaceChars,
        maxPatternLength,
        maxOutputLength,
        maxStates,
    )

    override fun toString(): String =
        "RegexOptions(dialect=$dialect, matchMode=$matchMode, charUniverse=$charUniverse, " +
            "charOrdering=$charOrdering, selection=$selection, customSpaceChars=$customSpaceChars, " +
            "maxPatternLength=$maxPatternLength, maxOutputLength=$maxOutputLength, maxStates=$maxStates)"

    public companion object {
        /** Default of [maxPatternLength]. */
        public const val DEFAULT_MAX_PATTERN_LENGTH: Int = 16_384

        /** Default of [maxOutputLength]. */
        public const val DEFAULT_MAX_OUTPUT_LENGTH: Int = 10_000

        /** Default of [maxStates]. */
        public const val DEFAULT_MAX_STATES: Int = 16_384

        /** Largest allowed [maxPatternLength]. The smallest is 1. */
        public const val MAX_ALLOWED_PATTERN_LENGTH: Int = 1_048_576

        /** Largest allowed [maxOutputLength]. The smallest is 0. */
        public const val MAX_ALLOWED_OUTPUT_LENGTH: Int = 1_000_000

        /** Largest allowed [maxStates]. The smallest is 1. */
        public const val MAX_ALLOWED_STATES: Int = 1_000_000

        /** The default of every option. */
        @JvmField
        public val DEFAULT: RegexOptions = builder().build()

        /** Options for JavaScript patterns: [RegexDialect.ECMA_262], [MatchMode.SUBSTRING], and defaults for the rest. */
        @JvmField
        public val ECMA_262: RegexOptions = ecma262Builder().build()

        /** Returns a builder that starts with [DEFAULT]. */
        @JvmStatic
        public fun builder(): RegexOptionsBuilder = RegexOptionsBuilder.create(RegexDialect.JAVA)

        /** Returns a builder that starts with [ECMA_262]. */
        @JvmStatic
        public fun ecma262Builder(): RegexOptionsBuilder = RegexOptionsBuilder.create(RegexDialect.ECMA_262)

        /** Creates options in Kotlin. The [block] changes what should differ from [DEFAULT]. */
        @JvmSynthetic
        public inline fun build(block: RegexOptionsBuilder.() -> Unit): RegexOptions =
            builder().apply(block).build()

        private const val CHAR_BYTES: Long = 2L

        @JvmSynthetic
        internal fun fromBuilder(builder: RegexOptionsBuilder): RegexOptions = RegexOptions(builder)
    }
}
