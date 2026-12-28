package art.galushko.deregex.limits

import art.galushko.deregex.CharUniverse
import art.galushko.deregex.Deregex
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.SelectionMode
import art.galushko.deregex.testsupport.CompileOutcomes.describe
import art.galushko.deregex.testsupport.compile
import art.galushko.deregex.testsupport.consecutiveCharacters
import art.galushko.deregex.testsupport.isolatedCharacters
import art.galushko.deregex.testsupport.over
import art.galushko.deregex.testsupport.overUnicode

/** An operation that works at size [fits] and passes the limit [limitName] at size [exceeds]. */
data class LimitCase(
    private val description: String,
    val limitName: String,
    val limit: Long,
    val fits: Int,
    val exceeds: Int,
    val use: (size: Int) -> Any?,
) {
    override fun toString(): String = "$limitName: $description"
}

/** A pattern that is nested far deeper than the limit, whether or not the nesting is closed. */
data class DeepNesting(private val description: String, val pattern: String, val ecma: Boolean = false) {
    override fun toString(): String = description
}

/** An index far into the values of a pattern that has to be walked, because its automaton would be too large. */
data class HugeIndex(val pattern: String, val index: Long, val options: RegexOptions = RegexOptions.DEFAULT, val workSteps: Long = 16_777_216L) {
    override fun toString(): String = "$pattern at $index"
}

/** An iteration over strings of [length] characters that ends in [outcome] before the first value. */
class FailingIteration(private val pattern: String, private val length: Int, private val maxStates: Int, val outcome: String) {
    fun retry(): List<String> {
        val options = RegexOptions.builder().maxOutputLength(length).maxStates(maxStates).build()
        val iterator = Deregex.compile(pattern, options).withLength(length, length).values().iterator()
        return List(3) { describe { "${iterator.next().length} characters" } }
    }

    override fun toString(): String = pattern
}

/** Tables of [ResourceLimitTest]. */
internal object LimitCases {
    private const val MIB: Long = 1_048_576L
    private const val LONGEST_PATTERN: Int = 1_048_576
    private const val WALK_MEMORY: String = "RegexLimitExceededException walkMemory 16777216"

    val WALKS_PAST_THE_MEMORY_LIMIT: List<FailingIteration> = listOf(
        FailingIteration("(a{1,3}){2589}", 4_346, 1_000_000, WALK_MEMORY),
        FailingIteration("a{100000}b*", 1_000_000, 131_072, WALK_MEMORY),
    )

    @JvmStatic
    fun failingIterations(): List<FailingIteration> = WALKS_PAST_THE_MEMORY_LIMIT + listOf(
        FailingIteration("^[ab]{0,7000}x[ab]{0,7000}$", 7_001, 65_536, "RegexLimitExceededException workSteps 64000000"),
        FailingIteration("a*", 240_000, 1, "RegexLimitExceededException workSteps 1000000"),
    )

    @JvmStatic
    fun all(): List<LimitCase> = patternLimits() + characterLimits() + automatonLimits() + nonMatchLimits() + generationLimits()

    private fun patternLimits(): List<LimitCase> = listOf(
        LimitCase("characters", "patternLength", 10L, fits = 10, exceeds = 11) { length ->
            compile("a".repeat(length)) { maxPatternLength(10) }
        },
        LimitCase("groups in groups", "astDepth", 128L, fits = 128, exceeds = 129) { depth ->
            Deregex.compile("(".repeat(depth) + "a" + ")".repeat(depth)).generate()
        },
        LimitCase("classes in classes", "astDepth", 128L, fits = 128, exceeds = 129) { depth ->
            Deregex.compile("[".repeat(depth) + "a" + "]".repeat(depth)).generate()
        },
        LimitCase("anchors", "astMemory", 10L * MIB, fits = 262_142, exceeds = 262_143) { count ->
            compile("^".repeat(count)) { maxPatternLength(LONGEST_PATTERN) }
        },
        LimitCase("empty branches", "astMemory", 10L * MIB, fits = 262_142, exceeds = 262_143) { count ->
            compile("|".repeat(count)) { maxPatternLength(LONGEST_PATTERN) }
        },
    )

    private fun characterLimits(): List<LimitCase> = listOf(
        LimitCase("ranges of a class", "rangeIntervals", 32_768L, fits = 32_768, exceeds = 32_769) { count ->
            compile("[${isolatedCharacters(count, first = 0x10000)}]") { maxPatternLength(LONGEST_PATTERN) }
        },
        LimitCase("ranges of the universe", "rangeIntervals", 32_768L, fits = 32_768, exceeds = 32_769) { count ->
            Deregex.compile("a", RegexOptions.DEFAULT.over(isolatedCharacters(count, first = 0x10000)))
        },
        LimitCase("ranges of the universe in the ECMA dialect", "rangeIntervals", 32_768L, fits = 32_000, exceeds = 32_769) { count ->
            Deregex.compile("a", RegexOptions.ECMA_262.over(isolatedCharacters(count, first = 0x10000)))
        },
        LimitCase("ranges of the space characters", "rangeIntervals", 32_768L, fits = 32_768, exceeds = 32_769) { count ->
            compile("\\s") { customSpaceChars(isolatedCharacters(count, first = 0x10001)) }
        },
        LimitCase("ranges around the space characters", "rangeIntervals", 32_768L, fits = 32_766, exceeds = 32_768) { count ->
            compile("\\S") { customSpaceChars(isolatedCharacters(count, first = 0x10001)) }
        },
        LimitCase("ranges that are no space characters", "rangeIntervals", 32_768L, fits = 32_766, exceeds = 32_768) { count ->
            compile("\\s") { customSpaceChars(isolatedCharacters(count, first = 0x10001)) }.generateNonMatching()
        },
        LimitCase("different classes of 24,575 ranges", "rangeMemory", 4L * MIB, fits = 6, exceeds = 7) { count ->
            Deregex.compile(differentNegatedClasses(count), RegexOptions.DEFAULT.over(isolatedCharacters(24_576, first = 0x10000)))
        },
        LimitCase("literals before a class", "minterms", 2_048L, fits = 2_046, exceeds = 2_047) { count ->
            Deregex.compile("a${consecutiveCharacters(count, '\u1000')}[ab]").generate()
        },
        LimitCase("literals after a class", "minterms", 2_048L, fits = 2_046, exceeds = 2_047) { count ->
            Deregex.compile("[ab]${consecutiveCharacters(count, '\u1000')}a").generate()
        },
        LimitCase("Unicode properties", "workSteps", 1_000_000L, fits = 14, exceeds = 18) { count ->
            compile(UNICODE_CATEGORIES.take(count).joinToString("") { name -> "\\p{$name}" }) { maxStates(2) }
        },
        LimitCase("Unicode blocks", "workSteps", 1_000_000L, fits = 10, exceeds = 270) { count ->
            compile(UNICODE_BLOCKS.take(count).joinToString("|") { name -> "\\p{In$name}" }) { maxStates(2) }
        },
    )

    private fun automatonLimits(): List<LimitCase> = listOf(
        LimitCase("characters before a lookbehind", "leftContexts", 256L, fits = 255, exceeds = 256) { count ->
            Deregex.compile(consecutiveCharacters(count, '\u0100').map { ch -> "$ch(?<=$ch)x" }.joinToString("|")).values().count()
        },
        LimitCase("copies of a character", "nfaStates", 131_072L, fits = 131_071, exceeds = 131_072) { count ->
            compile("a{$count}") { maxOutputLength(200_000) }
        },
        LimitCase("copies of optional characters", "nfaTransitions", 524_288L, fits = 1, exceeds = 1_000_000) { count ->
            compile("(?:a?b?){$count}") { maxOutputLength(1_000_000) }
        },
        LimitCase("branches of a repeat", "nfaTransitions", 524_288L, fits = 723, exceeds = 724) { count ->
            Deregex.compile("(?:${consecutiveCharacters(count, '\u1000').map { ch -> "${ch}a" }.joinToString("|")})+")
        },
        LimitCase("states of a lookahead", "states", 500L, fits = 2, exceeds = 16) { count ->
            compile("^(?=[ab]*a[ab]{$count})[ab]{20}$") { maxStates(500) }
        },
        LimitCase("states behind a lookahead", "productStates", 40L, fits = 2, exceeds = 20) { count ->
            compile("(?=[ab]*a[ab]{2})[ab]{$count}") { maxStates(40) }
        },
    )

    private fun nonMatchLimits(): List<LimitCase> = listOf(
        LimitCase("states of the complement", "states", 16L, fits = 2, exceeds = 3) { count ->
            compile("[ab]*a[ab]{$count}") { maxStates(16) }.generateNonMatching()
        },
        LimitCase("transitions of the complement", "dfaTransitions", 4_800L, fits = 60, exceeds = 70) { count ->
            compile("(?:${consecutiveCharacters(count, '\u1000').map { ch -> "${ch}a" }.joinToString("|")})+") { maxStates(300) }
                .generateNonMatching()
        },
        LimitCase("state sets of the complement", "subsetStorage", 4L * MIB, fits = 14, exceeds = 16) { count ->
            compile("[ab]*a[ab]{$count}") { maxStates(1_000_000) }.generateNonMatching()
        },
        LimitCase("memory of the complement", "nfaMemory", 16L * MIB, fits = 80_000, exceeds = 130_000) { count ->
            compile("[a-d]{$count}|a1|b2|c3|d4") { maxStates(131_072).maxOutputLength(131_070) }.generateNonMatching()
        },
        LimitCase("length of the non-match", "workSteps", 1_000_000L, fits = 500_000, exceeds = 1_000_000) { length ->
            compile("a") { maxStates(2).maxOutputLength(1_000_000) }.withLength(length, length).generateNonMatching()
        },
    )

    private fun generationLimits(): List<LimitCase> = listOf(
        LimitCase("random choice among long tails", "reachabilityMemory", 4L * MIB, fits = 100, exceeds = 20_000) { count ->
            compile(differentPairs(count, tail = "[ab]*")) {
                maxPatternLength(LONGEST_PATTERN).maxStates(1_000_000).selection(SelectionMode.Random(1L))
            }.generate()
        },
        LimitCase("tails of any length", "reachabilityMemory", 4L * MIB, fits = 1_900, exceeds = 4_000) { count ->
            compile("[ab]{0,$count}x[ab]{0,$count}") { maxStates(65_536).maxOutputLength(2 * count + 1) }
                .withLength(count + 1, count + 1).generateAt(1L)
        },
        LimitCase("state sets of a walk", "walkMemory", 16L * MIB, fits = 1_000, exceeds = 2_500) { count ->
            compile("(a{1,3}){$count}") { maxStates(1_000_000) }.withLength(2 * count, 2 * count).generateAt(0L)
        },
    )

    @JvmStatic
    fun deepNesting(): List<DeepNesting> = listOf(
        DeepNesting("5,000 groups", "(".repeat(5_000) + "a" + ")".repeat(5_000)),
        DeepNesting("5,000 groups with a character each", "(".repeat(5_000) + "a" + "b)".repeat(5_000)),
        DeepNesting("5,000 classes", "[".repeat(5_000) + "a" + "]".repeat(5_000)),
        DeepNesting("500,000 groups", "(".repeat(500_000) + ")".repeat(500_000)),
        DeepNesting("500,000 classes", "[".repeat(500_000) + "a" + "]".repeat(500_000)),
        DeepNesting("8,192 groups in a pattern of the greatest length", "(a".repeat(8_192) + "a".repeat(LONGEST_PATTERN - 3 * 8_192) + ")".repeat(8_192)),
        DeepNesting("8,192 groups with branches", "(a|".repeat(8_192) + "a|".repeat(100_000) + "a" + ")".repeat(8_192)),
        DeepNesting("1,048,576 open groups", "(".repeat(LONGEST_PATTERN)),
        DeepNesting("1,048,576 open groups in the ECMA dialect", "(".repeat(LONGEST_PATTERN), ecma = true),
        DeepNesting("1,048,576 open classes", "[".repeat(LONGEST_PATTERN)),
        DeepNesting("300,000 open lookaheads", "(?=".repeat(300_000)),
        DeepNesting("300,000 open negated classes with members", "[^a".repeat(300_000)),
        DeepNesting("20,000 named groups", (0 until 20_000).joinToString("") { i -> "(?<g$i>" } + "a" + ")".repeat(20_000)),
        DeepNesting("20,000 named groups in the ECMA dialect", (0 until 20_000).joinToString("") { i -> "(?<g$i>" } + "|b)".repeat(20_000), ecma = true),
    )

    @JvmStatic
    fun hugeIndexes(): List<HugeIndex> {
        val alphanumeric = (('a'..'z') + ('A'..'Z') + ('0'..'9')).joinToString("|")
        val wide = "(?:[a-zA-Z0-9]*a[a-zA-Z0-9]{20}|a[a-zA-Z0-9]*|$alphanumeric)"
        val fewStates = { universe: CharUniverse, maxStates: Int -> RegexOptions.builder().charUniverse(universe).maxStates(maxStates).build() }
        return listOf(
            HugeIndex(wide, 123_456_789L),
            HugeIndex(wide, 123_456_789L, fewStates(CharUniverse.ASCII_PRINTABLE, 64), workSteps = 1_000_000L),
            HugeIndex("(?:.*a.{20}|a.*)", 10_000_000_000L, fewStates(CharUniverse.ofChars("ab"), 32), workSteps = 1_000_000L),
            HugeIndex("(?:[ab]*a[ab]{20}|a[ab]*)", 100_000_000L, fewStates(CharUniverse.ofChars("ab"), 64), workSteps = 1_000_000L),
            HugeIndex("(?:[ab]*a[ab]{20}|a[ab]*)c{3000}[\\u0100-\\uD7FF]", Long.MAX_VALUE),
            HugeIndex("(?:[ab]*a[ab]{20}|a[ab]*)c{3000}.", Long.MAX_VALUE, RegexOptions.DEFAULT.overUnicode()),
        )
    }

    private val UNICODE_CATEGORIES: List<String> = listOf(
        "Lu", "Ll", "Lt", "Lm", "Lo", "Mn", "Mc", "Me", "Nd", "Nl", "No", "Pc", "Pd", "Ps", "Pe", "Pi", "Pf", "Po",
    )

    private val UNICODE_BLOCKS: List<String> = Character.UnicodeBlock::class.java.declaredFields
        .filter { field -> field.type == Character.UnicodeBlock::class.java && field.name != "SURROGATES_AREA" }
        .map { field -> field.name }

    private fun differentNegatedClasses(count: Int): String =
        (0 until count).joinToString("") { i -> "[^\\x{${(0x10000 + 2 * i).toString(16)}}]" }

    /** [count] different pairs of characters, each followed by [tail]. */
    private fun differentPairs(count: Int, tail: String = ""): String =
        (0 until count).joinToString("|") { i -> "${'\u1000' + i / 256}${'\u2000' + i % 256}$tail" }
}
