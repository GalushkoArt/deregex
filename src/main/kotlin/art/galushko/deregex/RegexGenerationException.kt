package art.galushko.deregex

/**
 * A pattern could not be compiled, or no string could be generated for it.
 *
 * @property pattern the pattern that caused the failure
 */
public sealed class RegexGenerationException protected constructor(
    message: String,
    public val pattern: String,
) : IllegalArgumentException(message)

/**
 * The pattern is not a valid regular expression in the chosen [RegexDialect].
 *
 * @property index offset of the invalid part in [pattern], in UTF-16 code units
 * @property detail what is wrong, for people to read
 */
public class RegexSyntaxException private constructor(
    pattern: String,
    public val index: Int,
    public val detail: String,
) : RegexGenerationException(
    message = "Invalid regex syntax at index $index in '${truncatePattern(pattern)}': $detail",
    pattern = pattern,
) {
    internal companion object {
        @JvmSynthetic
        internal fun create(
            pattern: String,
            index: Int,
            detail: String,
        ): RegexSyntaxException = RegexSyntaxException(pattern, index, detail)
    }
}

/**
 * The pattern is valid, but it uses a feature that this library does not support, such as a backreference.
 *
 * @property index offset of the feature in [pattern], in UTF-16 code units
 * @property feature name of the feature, for people to read
 */
public class UnsupportedRegexFeatureException private constructor(
    pattern: String,
    public val index: Int,
    public val feature: String,
) : RegexGenerationException(
    message = "Unsupported regex feature '$feature' at index $index in '${truncatePattern(pattern)}'",
    pattern = pattern,
) {
    internal companion object {
        @JvmSynthetic
        internal fun create(
            pattern: String,
            index: Int,
            feature: String,
        ): UnsupportedRegexFeatureException = UnsupportedRegexFeatureException(pattern, index, feature)
    }
}

/**
 * An operation needed more work or memory than it may use.
 *
 * The [list of limits](https://github.com/GalushkoArt/deregex/blob/main/docs/limits.md) explains each name and which
 * option raises it.
 *
 * @property limitName name of the limit, such as `workSteps`
 * @property limit value of the limit that was exceeded
 */
public class RegexLimitExceededException private constructor(
    pattern: String,
    public val limitName: String,
    public val limit: Long,
) : RegexGenerationException(
    message = "Regex limit '$limitName' ($limit) exceeded for '${truncatePattern(pattern)}'",
    pattern = pattern,
) {
    internal companion object {
        @JvmSynthetic
        internal fun create(
            pattern: String,
            limitName: String,
            limit: Long,
        ): RegexLimitExceededException = RegexLimitExceededException(pattern, limitName, limit)
    }
}

/**
 * There is no string to return.
 *
 * [Deregex.generate] and [Deregex.generateAt] throw it if nothing matches, for example for `a$b` or if the length bounds
 * exclude every match. [Deregex.generateNonMatching] throws it if everything matches.
 *
 * @property detail why there is no such string, for people to read
 */
public class UnsatisfiablePatternException private constructor(
    pattern: String,
    public val detail: String,
) : RegexGenerationException(
    message = "Cannot generate value for pattern '${truncatePattern(pattern)}': $detail",
    pattern = pattern,
) {
    internal companion object {
        @JvmSynthetic
        internal fun create(
            pattern: String,
            detail: String,
        ): UnsatisfiablePatternException = UnsatisfiablePatternException(pattern, detail)
    }
}

private const val MAX_PATTERN_PREVIEW_LENGTH = 80

private fun truncatePattern(pattern: String): String {
    if (pattern.length <= MAX_PATTERN_PREVIEW_LENGTH) {
        return pattern
    }
    val cut = if (Character.isHighSurrogate(pattern[MAX_PATTERN_PREVIEW_LENGTH - 1])) {
        MAX_PATTERN_PREVIEW_LENGTH - 1
    } else {
        MAX_PATTERN_PREVIEW_LENGTH
    }
    return pattern.substring(0, cut) + "..."
}
