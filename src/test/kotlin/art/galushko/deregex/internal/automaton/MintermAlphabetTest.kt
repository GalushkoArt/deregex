package art.galushko.deregex.internal.automaton

import art.galushko.deregex.CharOrdering
import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.internal.charset.CodePointRangeSet
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class MintermAlphabetTest {
    private val ctx = contextOf()

    @Test
    fun charactersThatNoPredicateTellsApartShareAMinterm() {
        val alphabet = MintermAlphabet.build(ctx, charSet("abcdef"), listOf(charSet("abc"), charSet("cd")))

        assertThat(alphabet.minterms).containsExactlyInAnyOrder(charSet("ab"), charSet("c"), charSet("d"), charSet("ef"))
    }

    @Test
    fun predicatesThatDoNotSplitTheDomainChangeNothing() {
        val alphabet = MintermAlphabet.build(ctx, charSet("ab"), listOf(charSet("ab"), charSet("abc"), charSet("xyz"), CodePointRangeSet.EMPTY))

        assertThat(alphabet.minterms).containsExactly(charSet("ab"))
    }

    @Test
    fun charactersOfOneAndOfTwoUnitsAreNeverInOneMinterm() {
        val alphabet = MintermAlphabet.build(ctx, charSet("ab\uD83D\uDE00"), predicates = emptyList())

        assertThat(alphabet.minterms).containsExactly(charSet("ab"), charSet("\uD83D\uDE00"))
        assertThat(alphabet.widths).containsExactly(1, 2)
        assertThat(alphabet.sizes).containsExactly(2, 1)
        assertThat(alphabet.hasSupplementary).isTrue()
    }

    @Test
    fun aPredicateConsistsOfTheMintermsThatMatchIt() {
        val predicate = charSet("bcd")
        val alphabet = MintermAlphabet.build(ctx, charSet("abcdef"), listOf(charSet("abc"), predicate))

        val matching = alphabet.matchingMinterms(predicate).map(alphabet.minterms::get)

        assertThat(matching).containsExactlyInAnyOrder(charSet("bc"), charSet("d"))
    }

    @Test
    fun anEmptyDomainHasNoMinterms() {
        assertThat(MintermAlphabet.build(ctx, CodePointRangeSet.EMPTY, listOf(charSet("a"))).size).isZero()
    }

    @Test
    fun theNumberOfMintermsIsLimited() {
        val limit = ctx.limits.maxMinterms
        val single = (0..limit).map { i -> CodePointRangeSet.ofSingle(0x4E00 + i) }

        assertThatThrownBy { MintermAlphabet.build(ctx, CodePointRangeSet.ALL_UNICODE_SCALARS, single) }
            .isInstanceOfSatisfying(RegexLimitExceededException::class.java) { e -> assertThat(e.limitName).isEqualTo("minterms") }
    }

    @Test
    fun theOrderOfTheCharactersFollowsTheOptions() {
        val predicates = listOf(charSet("A0"))

        val readable = MintermAlphabet.build(ctx, charSet("0Aa"), predicates)
        val byCodePoint = MintermAlphabet.build(
            contextOf(RegexOptions.builder().charOrdering(CharOrdering.CODE_POINT).build()), charSet("0Aa"), predicates,
        )

        assertThat(readable.orderingSegments.map { segment -> Char(segment.startCodePoint) }).containsExactly('a', 'A', '0')
        assertThat(byCodePoint.orderingSegments.map { segment -> Char(segment.startCodePoint) }).containsExactly('0', 'A', 'a')
    }
}
