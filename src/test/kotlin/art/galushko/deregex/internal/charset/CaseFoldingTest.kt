package art.galushko.deregex.internal.charset

import art.galushko.deregex.RegexDialect
import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.internal.charset.CodePointRangeSet.Companion.ALL_UNICODE_SCALARS
import art.galushko.deregex.internal.charset.CodePointRangeSet.Companion.ofChars
import art.galushko.deregex.internal.charset.CodePointRangeSet.Companion.ofRange
import art.galushko.deregex.internal.charset.CodePointRangeSet.Companion.ofRanges
import art.galushko.deregex.internal.charset.CodePointRangeSet.Companion.ofSingle
import art.galushko.deregex.internal.limits.RangeBudget
import art.galushko.deregex.internal.limits.WorkBudget
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatExceptionOfType
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import java.util.regex.Pattern
import kotlin.random.Random

class CaseFoldingTest {
    @ParameterizedTest
    @ValueSource(strings = ["", "(?i)", "(?iu)"])
    fun literalMatchesWhatItMatchesInJava(inlineFlags: String) {
        val text = JavaRegex.textOf(CASED)

        val differences = CASED.codePoints().filter { codePoint ->
            JavaRegex.matchedCodePoints("$inlineFlags${literal(codePoint)}", text) !=
                CaseFolding.foldSingle(codePoint, RegexDialect.JAVA, flagsOf(inlineFlags)).codePoints().toSet()
        }

        assertThat(differences.toList()).isEmpty()
    }

    @ParameterizedTest
    @CsvSource("JAVA, ''", "JAVA, (?i)", "JAVA, (?iu)", "ECMA_262, (?i)")
    fun characterWithoutAnotherCaseMatchesOnlyItself(dialect: RegexDialect, inlineFlags: String) {
        val others = ALL_UNICODE_SCALARS.subtract(CASED).codePoints()

        assertThat(others.filter { codePoint -> CaseFolding.foldSingle(codePoint, dialect, flagsOf(inlineFlags)) != ofSingle(codePoint) }.toList())
            .isEmpty()
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "A-Z", "a-z", "K-K", "\u212A-\u212A", "\u017F-\u017F", "İ-İ", "ı-ı", "ß-ß", "ẞ-ẞ", "α-ω", "Α-Ω", "ρ-ϛ", "ΐ-Ͽ", "à-ÿ",
            "\u0100-\u024F", "\u1E00-\u1FFF", "Ⓐ-ⓩ", "\uD801\uDC00-\uD801\uDC27", "\u0000-\uD7FF", "\uE000-\uFFFF", "\uD800\uDC00-\uDBFF\uDFFF",
        ],
    )
    fun rangeMatchesWhatItMatchesInJava(range: String) {
        val (start, end) = range.split('-').map { bound -> bound.codePointAt(0) }

        assertThat(CaseFolding.foldJavaUnicodeRanges(ofRange(start, end), RangeBudget.UNLIMITED))
            .isEqualTo(JavaRegex.charactersOf("(?iu)[$range]"))
    }

    @Test
    fun severalRangesMatchWhatTheyMatchInJava() {
        val random = Random(seed = 1)
        val cased = CASED.codePoints().toList()
        repeat(40) {
            val ranges = List(3) { cased.random(random).let { start -> start..start + random.nextInt(until = 40) } }
            val set = CodePointRangeSet.ofPackedRanges(ranges.flatMap { range -> listOf(range.first, range.last) }.toIntArray())
            val pattern = ranges.joinToString("", "(?iu)[", "]") { range -> "${literal(range.first)}-${literal(range.last)}" }

            assertThat(CaseFolding.foldJavaUnicodeRanges(set, RangeBudget.UNLIMITED)).`as`(pattern).isEqualTo(JavaRegex.charactersOf(pattern))
        }
    }

    @Test
    fun dottedCapitalIMatchesIAsALiteralButNotAsARange() {
        assertThat(CaseFolding.foldSingle('İ'.code, RegexDialect.JAVA, UNICODE_CASE)).isEqualTo(ofChars("Iiİı"))
        assertThat(CaseFolding.foldJavaUnicodeRanges(ofChars("İ"), RangeBudget.UNLIMITED)).isEqualTo(ofChars("İ"))
    }

    @Test
    fun ecmaDiffersFromUnicodeCaseInJavaOnlyForIAndSharpS() {
        val different = CASED.codePoints().filter { codePoint -> foldEcma(codePoint) != foldJava(codePoint) }

        assertThat(different.map { codePoint -> Character.toString(codePoint) }.toList()).containsExactly("I", "i", "ß", "İ", "ı")
        assertThat(foldEcma('i'.code)).isEqualTo(ofChars("Ii"))
        assertThat(foldEcma('İ'.code)).isEqualTo(ofChars("İ"))
        assertThat(foldEcma('ı'.code)).isEqualTo(ofChars("ı"))
        assertThat(foldEcma('ß'.code)).isEqualTo(ofChars("ßẞ"))
    }

    @ParameterizedTest
    @CsvSource("JAVA, ''", "JAVA, (?i)", "JAVA, (?iu)", "ECMA_262, (?i)")
    fun setMatchesWhatItsCharactersMatch(dialect: RegexDialect, inlineFlags: String) {
        val random = Random(seed = 1)
        val cased = CASED.codePoints().toList()
        repeat(60) {
            val start = cased.random(random)
            val set = ofRange(start, start + random.nextInt(until = 300)).union(ofSingle(cased.random(random)))
            val expected = set.codePoints().map { codePoint -> CaseFolding.foldSingle(codePoint, dialect, flagsOf(inlineFlags)) }
                .fold(CodePointRangeSet.EMPTY) { union, matches -> union.union(matches) }

            assertThat(CaseFolding.foldRangeSet(set, dialect, flagsOf(inlineFlags), RangeBudget.UNLIMITED)).isEqualTo(expected)
        }
    }

    @Test
    fun setWithoutAnyOtherCaseStaysTheSame() {
        val digits = ofRanges('0'..'9')
        val letters = ofRanges('A'..'Z')

        assertThat(CaseFolding.foldRangeSet(digits, RegexDialect.JAVA, UNICODE_CASE, RangeBudget.UNLIMITED)).isSameAs(digits)
        assertThat(CaseFolding.foldRangeSet(letters, RegexDialect.JAVA, RegexFlags.NONE, RangeBudget.UNLIMITED)).isSameAs(letters)
        assertThat(CaseFolding.foldJavaUnicodeRanges(digits, RangeBudget.UNLIMITED)).isSameAs(digits)
    }

    @Test
    fun onlyTheseCharactersOfLatin1MatchCharactersAboveIt() {
        val latin1 = 0..0xFF
        val folding = latin1.filter { codePoint -> CaseFolding.foldsAboveLatin1(codePoint, RegexDialect.JAVA, UNICODE_CASE) }

        assertThat(folding.map { codePoint -> codePoint.toChar() }).containsExactly('I', 'K', 'S', 'i', 'k', 's', 'µ', 'Å', 'å', 'ÿ')
        assertThat(latin1.filter { codePoint -> CaseFolding.foldsAboveLatin1(codePoint, RegexDialect.JAVA, ASCII_CASE) }).isEmpty()
        assertThat(latin1.filter { codePoint -> CaseFolding.foldsAboveLatin1(codePoint, RegexDialect.ECMA_262, UNICODE_CASE) }).isEmpty()
        assertThat(CaseFolding.foldsAboveLatin1(0x100, RegexDialect.ECMA_262, RegexFlags.NONE)).isTrue()
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "(?i)", "(?iu)"])
    fun literalInAClassMakesJavaSearchByCodePoints(inlineFlags: String) {
        // The second alternative matches at any index but the first. Java does not try the one inside of the emoji if it
        // searches by code points.
        val differences = (0..0x10_100).filter { codePoint ->
            val matcher = Pattern.compile("$inlineFlags[${literal(codePoint)}]|(?!^)").matcher("\uD83D\uDE00")
            val searchesByCodePoints = matcher.find() && matcher.start() == 2
            searchesByCodePoints != CaseFolding.needsCodePointSearch(codePoint, flagsOf(inlineFlags))
        }

        assertThat(differences).isEmpty()
    }

    @Test
    fun foldingASetCostsWork() {
        val budget = RangeBudget("p", maxIntervals = 1_000, memory = null, work = WorkBudget("p", limit = 1_000))

        assertThatExceptionOfType(RegexLimitExceededException::class.java)
            .isThrownBy { CaseFolding.foldRangeSet(ofChars("a"), RegexDialect.ECMA_262, ASCII_CASE, budget) }
        assertThatExceptionOfType(RegexLimitExceededException::class.java)
            .isThrownBy { CaseFolding.foldJavaUnicodeRanges(ofChars("a"), budget) }
        assertThat(CaseFolding.foldRangeSet(ofChars("a"), RegexDialect.JAVA, ASCII_CASE, budget)).isEqualTo(ofChars("Aa"))
    }

    private fun foldJava(codePoint: Int): CodePointRangeSet = CaseFolding.foldSingle(codePoint, RegexDialect.JAVA, UNICODE_CASE)

    private fun foldEcma(codePoint: Int): CodePointRangeSet = CaseFolding.foldSingle(codePoint, RegexDialect.ECMA_262, ASCII_CASE)

    private fun literal(codePoint: Int): String = "\\x{${codePoint.toString(radix = 16)}}"

    private companion object {
        private val ASCII_CASE: RegexFlags = RegexFlags.IGNORE_CASE
        private val UNICODE_CASE: RegexFlags = RegexFlags.IGNORE_CASE + RegexFlags.UNICODE_CASE

        /** All characters that have another case or are the other case of a character. */
        private val CASED: CodePointRangeSet = ALL_UNICODE_SCALARS.codePoints()
            .flatMap { codePoint ->
                listOf(Character.toUpperCase(codePoint), Character.toLowerCase(codePoint))
                    .filter { other -> other != codePoint }
                    .flatMap { other -> listOf(codePoint, codePoint, other, other) }
            }
            .let { bounds -> CodePointRangeSet.ofPackedRanges(bounds.toList().toIntArray()) }
    }
}
