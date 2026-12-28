package art.galushko.deregex.testsupport

import art.galushko.deregex.CharUniverse
import art.galushko.deregex.Deregex
import art.galushko.deregex.MatchMode
import art.galushko.deregex.RegexDialect
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.RegexSyntaxException
import art.galushko.deregex.UnsupportedRegexFeatureException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy

/** Options of the ECMA dialect that match whole strings, like the defaults of the Java dialect. */
internal val ECMA_FULL: RegexOptions = RegexOptions.ecma262Builder().matchMode(MatchMode.FULL).build()

/** Options that match whole strings, one for each dialect. */
internal val BOTH_DIALECTS: List<RegexOptions> = listOf(RegexOptions.DEFAULT, ECMA_FULL)

/** Options of the Java dialect that look for a match anywhere, like the defaults of the ECMA dialect. */
internal val JAVA_SUBSTRING: RegexOptions = RegexOptions.builder().matchMode(MatchMode.SUBSTRING).build()

/** The same options with a universe of exactly the characters of [chars]. */
internal fun RegexOptions.over(chars: String): RegexOptions = toBuilder().charUniverse(CharUniverse.ofChars(chars)).build()

/** The same options with all of Unicode as the universe. */
internal fun RegexOptions.overUnicode(): RegexOptions = toBuilder().charUniverse(CharUniverse.UNICODE).build()

/**
 * Asserts that [pattern] generates [expected] and nothing else, in this order.
 * For the Java dialect, `java.util.regex` has to agree that every expected value matches.
 */
internal fun assertGenerates(pattern: String, vararg expected: String, options: RegexOptions = RegexOptions.DEFAULT) {
    // One value more than expected is enough to see that a pattern generates too much, even if it has no end.
    val generated = Deregex.compile(pattern, options).values().take(expected.size + 1).toList()

    assertThat(generated.map(::escaped)).describedAs("values of %s", escaped(pattern)).isEqualTo(expected.map(::escaped))
    if (options.dialect == RegexDialect.JAVA && options.customSpaceChars == null) {
        expected.forEach { value -> PatternOracle.assertMatches(pattern, value, options.matchMode) }
    }
}

/** Asserts that [pattern] generates each character of [characters] and nothing else, in this order. */
internal fun assertGeneratesCharacters(pattern: String, characters: String, options: RegexOptions = RegexOptions.DEFAULT) {
    val expected = characters.codePoints().toArray().map(Character::toString)
    assertGenerates(pattern, *expected.toTypedArray(), options = options)
}

/** Asserts that [pattern] is valid and matches nothing. */
internal fun assertMatchesNothing(pattern: String, options: RegexOptions = RegexOptions.DEFAULT) {
    assertThat(Deregex.compile(pattern, options).generateOrNull()).describedAs("first value of %s", escaped(pattern)).isNull()
}

/** Asserts that [pattern] is invalid from [index] on, for the reason [detail]. */
internal fun assertSyntaxError(pattern: String, index: Int, detail: String, options: RegexOptions = RegexOptions.DEFAULT) {
    assertThatThrownBy { Deregex.compile(pattern, options) }
        .describedAs("compiling %s", escaped(pattern))
        .isInstanceOfSatisfying(RegexSyntaxException::class.java) { error ->
            assertThat("@${error.index}: ${error.detail}").describedAs(escaped(pattern)).isEqualTo("@$index: $detail")
            assertThat(error.pattern).isEqualTo(pattern)
        }
}

/** Asserts that [pattern] is valid but uses [feature] at [index], which the library does not support. */
internal fun assertUnsupported(pattern: String, index: Int, feature: String, options: RegexOptions = RegexOptions.DEFAULT) {
    assertThatThrownBy { Deregex.compile(pattern, options) }
        .describedAs("compiling %s", escaped(pattern))
        .isInstanceOfSatisfying(UnsupportedRegexFeatureException::class.java) { error ->
            assertThat("@${error.index}: ${error.feature}").describedAs(escaped(pattern)).isEqualTo("@$index: $feature")
            assertThat(error.pattern).isEqualTo(pattern)
        }
}
