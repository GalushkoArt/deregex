package art.galushko.deregex.internal.charset

import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.internal.charset.CodePointRangeSet.Companion.ALL_UNICODE_SCALARS
import art.galushko.deregex.internal.charset.CodePointRangeSet.Companion.EMPTY
import art.galushko.deregex.internal.charset.CodePointRangeSet.Companion.ofChars
import art.galushko.deregex.internal.charset.CodePointRangeSet.Companion.ofPackedRanges
import art.galushko.deregex.internal.charset.CodePointRangeSet.Companion.ofRange
import art.galushko.deregex.internal.charset.CodePointRangeSet.Companion.ofRanges
import art.galushko.deregex.internal.charset.CodePointRangeSet.Companion.ofSingle
import art.galushko.deregex.internal.limits.ByteBudget
import art.galushko.deregex.internal.limits.RangeBudget
import art.galushko.deregex.internal.limits.WorkBudget
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatIllegalArgumentException
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import kotlin.random.Random

class CodePointRangeSetTest {
    @Test
    fun emptySetHasNoCharacters() {
        assertThat(EMPTY.isEmpty).isTrue()
        assertThat(EMPTY.size).isZero()
        assertThat(EMPTY.intervalCount).isZero()
        assertThat(EMPTY.hasSupplementary).isFalse()
        assertThat(EMPTY.contains('a'.code)).isFalse()
        assertThatThrownBy { EMPTY.minCodePoint() }.isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun setOfAllCharactersLeavesOutTheSurrogates() {
        assertThat(ALL_UNICODE_SCALARS.toRawIntervals()).containsExactly(0, 0xD7FF, 0xE000, 0x10FFFF)
        assertThat(ALL_UNICODE_SCALARS.size).isEqualTo(1_112_064)
        assertThat(listOf(-1, 0xD800, 0xDFFF, 0x110000).filter(ALL_UNICODE_SCALARS::contains)).isEmpty()
        assertThat(ofRange(0xD7FE, 0xE001).toRawIntervals()).containsExactly(0xD7FE, 0xD7FF, 0xE000, 0xE001)
        assertThat(ofRange(0xD900, 0xDA00)).isSameAs(EMPTY)
    }

    @Test
    fun containsOnlyWhatIsInARange() {
        val set = ofRanges('b'..'d', 'f'..'f', 'h'..'i')

        assertThat(('a'..'j').filter { char -> set.contains(char.code) }).containsExactly('b', 'c', 'd', 'f', 'h', 'i')
        assertThat(set.minCodePoint()).isEqualTo('b'.code)
    }

    @Test
    fun rangesMayOverlapAndComeInAnyOrder() {
        val bounds = intArrayOf('e'.code, 'g'.code, 'a'.code, 'c'.code, 'd'.code, 'e'.code, 'x'.code, 'x'.code)
        val set = ofPackedRanges(bounds)
        bounds.fill(0)

        assertThat(set).isEqualTo(ofRanges('a'..'g', 'x'..'x'))
        assertThat(set.toRawIntervals()).containsExactly('a'.code, 'g'.code, 'x'.code, 'x'.code)
    }

    @Test
    fun unionMergesTouchingRanges() {
        assertThat(ofRanges('a'..'c').union(ofRanges('d'..'f')).toRawIntervals()).containsExactly('a'.code, 'f'.code)
        assertThat(ofRanges('a'..'c').union(ofRanges('e'..'f')).intervalCount).isEqualTo(2)
    }

    @Test
    fun operationsAgreeWithSetsOfNumbers() {
        val random = Random(seed = 1)
        repeat(3_000) {
            val left = randomCodePoints(random)
            val right = randomCodePoints(random)
            val leftSet = setOf(left)
            val rightSet = setOf(right)

            assertThat(leftSet.codePoints().toList()).isEqualTo(left.sorted())
            assertThat(leftSet.union(rightSet)).isEqualTo(setOf(left + right))
            assertThat(leftSet.intersect(rightSet)).isEqualTo(setOf(left intersect right))
            assertThat(leftSet.subtract(rightSet)).isEqualTo(setOf(left - right))
            assertThat(leftSet.isSubsetOf(rightSet, RangeBudget.UNLIMITED)).isEqualTo(right.containsAll(left))
            assertThat((left intersect right).all(leftSet::contains)).isTrue()
        }
    }

    @Test
    fun complementHasAllOtherCharacters() {
        val set = ofRanges('a'..'f', '\uFFFF'..'\uFFFF')
        val complement = set.complement()

        assertThat(complement.size).isEqualTo(ALL_UNICODE_SCALARS.size - set.size)
        assertThat(complement.intersect(set)).isSameAs(EMPTY)
        assertThat(complement.complement()).isEqualTo(set)
        assertThat(EMPTY.complement()).isEqualTo(ALL_UNICODE_SCALARS)
        assertThat(ALL_UNICODE_SCALARS.complement()).isSameAs(EMPTY)
    }

    @Test
    fun splitCutsTheRangeAroundTheLastCharacterOfOneChar() {
        val (bmp, supplementary) = ofRange(0xFFFE, 0x10002).union(ofChars("a")).splitBmpAndSupplementary()

        assertThat(bmp.toRawIntervals()).containsExactly('a'.code, 'a'.code, 0xFFFE, 0xFFFF)
        assertThat(supplementary.toRawIntervals()).containsExactly(0x10000, 0x10002)
    }

    @Test
    fun splitOfASetWithCharactersOfOneWidthIsTheSetItself() {
        val bmp = ofRange(0xE000, 0xFFFF)
        val supplementary = ofRange(0x10000, 0x10FFFF)

        assertThat(bmp.hasSupplementary).isFalse()
        assertThat(bmp.splitBmpAndSupplementary()).isEqualTo(bmp to EMPTY)
        assertThat(supplementary.hasSupplementary).isTrue()
        assertThat(supplementary.splitBmpAndSupplementary()).isEqualTo(EMPTY to supplementary)
        assertThat(bmp.union(supplementary).splitBmpAndSupplementary()).isEqualTo(bmp to supplementary)
    }

    @Test
    fun charactersOfATextMayRepeatAndComeInAnyOrder() {
        assertThat(ofChars("cbaab")).isEqualTo(ofRanges('a'..'c'))
        assertThat(ofChars("")).isSameAs(EMPTY)
        // The first and the last character that take one and two `char` values.
        assertThat(ofChars("\u0000\uFFFF\uD800\uDC00\uDBFF\uDFFF").toRawIntervals())
            .containsExactly(0, 0, 0xFFFF, 0x10000, 0x10FFFF, 0x10FFFF)
    }

    @Test
    fun textMayNotHaveHalfACharacter() {
        assertThatIllegalArgumentException().isThrownBy { ofChars("a\uD83D", name = "chars") }
            .withMessage("chars contains an unpaired high surrogate at index 1")
        assertThatIllegalArgumentException().isThrownBy { ofChars("\uD83D\uDE00\uDE00", name = "chars") }
            .withMessage("chars contains an unpaired low surrogate at index 2")
    }

    @Test
    fun matchingAsksForEveryCharacterButNoSurrogate() {
        var calls = 0
        val set = CodePointRangeSet.matching { codePoint ->
            calls++
            codePoint in 0xD7FF..0xE000 || codePoint == 0x10FFFF
        }

        assertThat(calls).isEqualTo(ALL_UNICODE_SCALARS.size)
        assertThat(set.toRawIntervals()).containsExactly(0xD7FF, 0xD7FF, 0xE000, 0xE000, 0x10FFFF, 0x10FFFF)
    }

    @ParameterizedTest
    @ValueSource(ints = [-1, 0xD800, 0xDFFF, 0x110000])
    fun singleCodePointMustBeACharacter(codePoint: Int) {
        assertThatIllegalArgumentException().isThrownBy { ofSingle(codePoint) }.withMessageStartingWith("Not a character")
    }

    @Test
    fun rangesMustBeInOrderAndComplete() {
        val bounds = listOf(intArrayOf('z'.code, 'a'.code), intArrayOf(-1, 5), intArrayOf(5, 0x110000), intArrayOf(1, 2, 3))

        assertThat(bounds).allSatisfy { invalid ->
            assertThatIllegalArgumentException().isThrownBy { ofPackedRanges(invalid) }
        }
    }

    @Test
    fun setsWithTheSameCharactersAreEqual() {
        val set = ofChars("abcx")

        assertThat(set).isEqualTo(ofRanges('a'..'c', 'x'..'x')).hasSameHashCodeAs(ofRanges('a'..'c', 'x'..'x'))
        assertThat(set).isNotEqualTo(ofChars("abc")).isNotEqualTo(ofChars("abcy"))
        assertThat(set).hasToString("[U+0061..U+0063, U+0078]")
    }

    @Test
    fun noResultMayHaveMoreRangesThanTheLimit() {
        val budget = RangeBudget(pattern = "p", maxIntervals = 3, memory = null, work = null)
        val twoRanges = ofChars("ae")
        val fourRanges = ofChars("aceg")
        val tooLarge = listOf(
            { ofPackedRanges(fourRanges.toRawIntervals(), budget) },
            { twoRanges.union(ofChars("cg"), budget) },
            { fourRanges.intersect(ALL_UNICODE_SCALARS.subtract(ofChars("x")), budget) },
            { fourRanges.complement(budget) },
            // The set itself is the result here, because the other set makes no difference.
            { fourRanges.union(EMPTY, budget) },
            { fourRanges.subtract(EMPTY, budget) },
            { ALL_UNICODE_SCALARS.intersect(fourRanges, budget) },
        )

        assertThat(tooLarge).allSatisfy { operation ->
            assertThatThrownBy { operation() }.isInstanceOfSatisfying(RegexLimitExceededException::class.java) { exceeded ->
                assertThat(exceeded.limitName).isEqualTo("rangeIntervals")
                assertThat(exceeded.limit).isEqualTo(3L)
            }
        }
        assertThat(twoRanges.union(ofChars("c"), budget).intervalCount).isEqualTo(3)
    }

    @Test
    fun operationCostsOneStepForEveryRangeAndTheMemoryOfItsResult() {
        val memory = ByteBudget("p", "rangeMemory", limitBytes = 10_000)
        val work = WorkBudget("p", limit = 10_000)

        val union = ofChars("aceg").union(ofChars("ik"), RangeBudget("p", maxIntervals = 100, memory, work))

        assertThat(work.used).isEqualTo(6)
        assertThat(memory.usedBytes).isEqualTo(union.retainedBytes).isEqualTo(6L * 2 * Int.SIZE_BYTES)
    }

    /** Up to 40 numbers in short runs. Half of the time they are around the surrogates. */
    private fun randomCodePoints(random: Random): Set<Int> {
        val offset = if (random.nextBoolean()) 0xD7F0 else 0
        return (0 until random.nextInt(until = 12))
            .flatMap { random.nextInt(until = 60).let { start -> start..start + random.nextInt(until = 4) } }
            .map { number -> offset + number + if (offset + number >= 0xD800) 0x800 else 0 }
            .toSet()
    }

    private fun setOf(codePoints: Collection<Int>): CodePointRangeSet =
        ofPackedRanges(codePoints.flatMap { codePoint -> listOf(codePoint, codePoint) }.toIntArray())
}
