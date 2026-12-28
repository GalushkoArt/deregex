package art.galushko.deregex.internal.charset

import art.galushko.deregex.CharOrdering
import art.galushko.deregex.internal.charset.CodePointRangeSet.Companion.ALL_UNICODE_SCALARS
import art.galushko.deregex.internal.charset.CodePointRangeSet.Companion.ofChars
import art.galushko.deregex.internal.charset.CodePointRangeSet.Companion.ofRanges
import art.galushko.deregex.internal.charset.CodePointRangeSet.Companion.ofSingle
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

class CharOrderTableTest {
    @ParameterizedTest
    @EnumSource(CharOrdering::class)
    fun everyCharacterHasOnePlace(ordering: CharOrdering) {
        val codePoints = inOrder(ordering, ALL_UNICODE_SCALARS)

        assertThat(codePoints.sorted()).isEqualTo(ALL_UNICODE_SCALARS.codePoints().toList())
    }

    @Test
    fun codePointOrderIsAscending() {
        assertThat(inOrder(CharOrdering.CODE_POINT, ALL_UNICODE_SCALARS)).isSorted()
    }

    @Test
    fun readableOrderStartsWithWhatPeopleType() {
        val start = inOrder(CharOrdering.READABLE, ALL_UNICODE_SCALARS).take(190).joinToString("") { Character.toString(it) }

        assertThat(start).isEqualTo(
            "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789" +
                "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~ " +
                "àáâãäåæçèéêëìíîïðñòóôõöøùúûüýþÿßÀÁÂÃÄÅÆÇÈÉÊËÌÍÎÏÐÑÒÓÔÕÖØÙÚÛÜÝÞ" +
                "¡¢£¤¥¦§¨©ª«¬\u00AD®¯°±²³´µ¶·¸¹º»¼½¾¿×÷",
        )
    }

    @Test
    fun readableOrderEndsWithLineBreaksAndControlCharacters() {
        val codePoints = inOrder(CharOrdering.READABLE, ALL_UNICODE_SCALARS)
        val controls = (0x00..0x08) + (0x0E..0x1F) + (0x7F..0x84) + (0x86..0x9F)

        assertThat(codePoints.drop(190).take(3)).containsExactly(0x100, 0x101, 0x102)
        assertThat(codePoints.takeLast(controls.size + 10)).isEqualTo(
            listOf(0x10FFFF, 0x0A, 0x0D, 0x09, 0x0C, 0x0B, 0xA0, 0x2028, 0x2029, 0x85) + controls,
        )
    }

    @Test
    fun mintermsAreCutWhereTheOrderOrTheWidthChanges() {
        val letters = ofRanges('A'..'B', 'a'..'b')
        val rest = ofChars("c\uFFFF\uD800\uDC00\uD83D\uDE00")

        assertThat(CharOrderTable.orderingSegments(CharOrdering.READABLE, listOf(letters, rest))).containsExactly(
            OrderingSegment(mintermId = 0, startCodePoint = 'a'.code, count = 2, utf16Width = 1),
            OrderingSegment(mintermId = 1, startCodePoint = 'c'.code, count = 1, utf16Width = 1),
            OrderingSegment(mintermId = 0, startCodePoint = 'A'.code, count = 2, utf16Width = 1),
            OrderingSegment(mintermId = 1, startCodePoint = 0xFFFF, count = 1, utf16Width = 1),
            OrderingSegment(mintermId = 1, startCodePoint = 0x10000, count = 1, utf16Width = 2),
            OrderingSegment(mintermId = 1, startCodePoint = 0x1F600, count = 1, utf16Width = 2),
        )
    }

    @Test
    fun codePointOrderInterleavesTheMinterms() {
        val segments = CharOrderTable.orderingSegments(CharOrdering.CODE_POINT, listOf(ofChars("ac"), ofSingle('b'.code)))

        assertThat(segments.map { segment -> segment.mintermId }).containsExactly(0, 1, 0)
        assertThat(segments.map { segment -> segment.startCodePoint }).containsExactly('a'.code, 'b'.code, 'c'.code)
    }

    private fun inOrder(ordering: CharOrdering, characters: CodePointRangeSet): List<Int> =
        CharOrderTable.orderingSegments(ordering, listOf(characters)).flatMap { segment ->
            segment.startCodePoint until segment.startCodePoint + segment.count
        }
}
