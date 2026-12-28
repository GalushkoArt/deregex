package art.galushko.deregex.testsupport

import art.galushko.deregex.Deregex
import art.galushko.deregex.MatchMode
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.RegexSyntaxException
import art.galushko.deregex.UnsupportedRegexFeatureException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import java.util.BitSet
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/** Compares what the library generates for a Java pattern with what `java.util.regex` matches. */
internal object JdkComparison {
    /** All 1,112,064 characters of Unicode, that is, every code point except the surrogates. */
    val ALL_CHARACTERS: IntArray = ((0..0xD7FF) + (0xE000..Character.MAX_CODE_POINT)).toIntArray()

    /** ASCII, Latin-1, and the next letters that case mappings lead to. */
    private val FIRST_CHARACTERS: IntArray = ALL_CHARACTERS.copyOf(0x0300)

    /**
     * Asserts that [pattern] generates exactly the strings over [alphabet] that `java.util.regex` matches, in order,
     * and that the string generated as not matching does not match.
     */
    fun assertSameStrings(
        pattern: String,
        alphabet: String,
        maxLength: Int,
        matchMode: MatchMode = MatchMode.FULL,
        base: RegexOptions = RegexOptions.DEFAULT,
    ) {
        val options = base.over(alphabet).toBuilder().matchMode(matchMode).maxOutputLength(maxLength).build()
        val generator = Deregex.compile(pattern, options)
        val expected = BruteForceOracle.matchingStrings(pattern, alphabet, maxLength, matchMode, options.charOrdering)

        assertThat(generator.values().toList().map(::escaped))
            .describedAs("values of %s in %s mode", escaped(pattern), matchMode)
            .isEqualTo(expected.map(::escaped))
        generator.generateNonMatchingOrNull()?.let { value -> PatternOracle.assertDoesNotMatch(pattern, value, matchMode) }
    }

    /**
     * Asserts that [pattern], which matches single characters only, generates every character of [characters] that
     * `java.util.regex` matches, and nothing that it does not match. In other dialects, [jdkPattern] says the same in Java.
     */
    fun assertSameCharacters(
        pattern: String,
        characters: IntArray = FIRST_CHARACTERS,
        base: RegexOptions = RegexOptions.DEFAULT,
        jdkPattern: String = pattern,
    ) {
        val options = if (characters === ALL_CHARACTERS) base.overUnicode() else base.over(String(characters, 0, characters.size))
        val generated = BitSet()
        Deregex.compile(pattern, options).values().forEach { value -> generated.set(value.codePointAt(0)) }
        val matcher = Pattern.compile(jdkPattern).matcher("")
        val matches = { codePoint: Int -> matcher.reset(Character.toString(codePoint)).matches() }
        val missing = characters.filter { codePoint -> !generated.get(codePoint) && matches(codePoint) }
        val wrong = generated.stream().filter { codePoint -> !matches(codePoint) }.boxed().toList()

        assertThat("missing ${describe(missing)}, wrong ${describe(wrong)}")
            .describedAs("characters of %s", escaped(pattern))
            .isEqualTo("missing [], wrong []")
    }

    /** Asserts that [pattern] is invalid for both the library and `java.util.regex`. */
    fun assertBothReject(pattern: String) {
        assertThatThrownBy { Pattern.compile(pattern) }
            .describedAs("java.util.regex compiling %s", escaped(pattern))
            .isInstanceOf(PatternSyntaxException::class.java)
        assertThatThrownBy { Deregex.compile(pattern) }
            .describedAs("compiling %s", escaped(pattern))
            .isInstanceOf(RegexSyntaxException::class.java)
    }

    /** Asserts that the library calls exactly those of [patterns] invalid that `java.util.regex` rejects. */
    fun assertSameValidity(patterns: List<String>) {
        val differences = patterns.filter { pattern -> isValid(pattern) != isValidForJdk(pattern) }

        assertThat(differences.map(::escaped)).describedAs("patterns that only one side accepts").isEmpty()
    }

    fun isValidForJdk(pattern: String): Boolean = try {
        Pattern.compile(pattern)
        true
    } catch (_: PatternSyntaxException) {
        false
    }

    private fun describe(codePoints: List<Int>): String = codePoints.take(10).map { codePoint -> escaped(Character.toString(codePoint)) }.toString()

    /** An unsupported pattern is valid too. */
    private fun isValid(pattern: String): Boolean = try {
        Deregex.compile(pattern)
        true
    } catch (_: UnsupportedRegexFeatureException) {
        true
    } catch (_: RegexSyntaxException) {
        false
    }
}
