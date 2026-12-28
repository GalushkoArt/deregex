package art.galushko.deregex.limits

import art.galushko.deregex.CharUniverse
import art.galushko.deregex.Deregex
import art.galushko.deregex.MatchMode
import art.galushko.deregex.RegexDialect
import art.galushko.deregex.RegexOptionsBuilder
import art.galushko.deregex.SelectionMode
import art.galushko.deregex.testsupport.CompileOutcomes.describe
import art.galushko.deregex.testsupport.TestThreads
import art.galushko.deregex.testsupport.compile
import art.galushko.deregex.testsupport.isolatedCharacters

/** One use of a large pattern, and what it has to end in. */
internal data class LowMemoryCase(val description: String, val outcome: String, val use: () -> String)

/** Child JVM entry point of [LowMemoryTest]. Its argument is the name of a group in [LowMemoryCases]. */
internal object LowMemoryProbe {
    @JvmStatic
    fun main(args: Array<String>) {
        val group = args.single()
        val cases = LowMemoryCases.GROUPS[group] ?: LowMemoryCases.DEEPEST_NESTING.getValue(group)
        cases.forEach { case -> println("${case.description}: ${describe(case.use)}") }
    }
}

/** Large patterns, grouped by what takes the memory. The cases of a group share a JVM and run in this order. */
internal object LowMemoryCases {
    private const val LONGEST_PATTERN: Int = 1_048_576
    private const val DEPTH: Int = 128
    private const val AST_MEMORY: String = "RegexLimitExceededException astMemory 10485760"
    private const val NFA_MEMORY: String = "RegexLimitExceededException nfaMemory 16777216"
    private const val NFA_STATES: String = "RegexLimitExceededException nfaStates 131072"
    private const val NFA_TRANSITIONS: String = "RegexLimitExceededException nfaTransitions 524288"
    private const val RANGE_INTERVALS: String = "RegexLimitExceededException rangeIntervals 32768"
    private const val RANGE_MEMORY: String = "RegexLimitExceededException rangeMemory 4194304"
    private const val WALK_MEMORY: String = "RegexLimitExceededException walkMemory 16777216"

    /** The limits for work with the default `maxStates` and with a large one. */
    private const val DEFAULT_WORK_LIMIT: String = "RegexLimitExceededException workSteps 16777216"
    private const val GREATEST_WORK_LIMIT: String = "RegexLimitExceededException workSteps 64000000"

    /** 64,007 characters, with a word boundary that needs an automaton for assertions. */
    private const val LONG_BODY: String = "\\b[a-h]{64000}abcdefg"

    val GROUPS: Map<String, List<LowMemoryCase>> = mapOf(
        "syntax trees" to syntaxTrees(),
        "nested classes" to nestedClasses(),
        "many ranges" to manyRanges(),
        "automata" to automata(),
        "ambiguity checks" to ambiguityChecks(),
        "assertions" to assertions(),
        "equal lookaheads" to equalLookaheads(),
        "different lookaheads" to differentLookaheads(),
        "lookaheads for characters" to lookaheadsForCharacters(),
        "complements" to complements(),
        "walks" to walks(),
        "iterators" to iterators(),
        "random choice" to randomChoice(),
        "eight threads" to eightThreads(),
        "case folding" to caseFolding(),
    )

    val DEEPEST_NESTING: Map<String, List<LowMemoryCase>> = deepestNesting()

    private fun syntaxTrees(): List<LowMemoryCase> {
        val outcomeOf = { pattern: String -> compiled(pattern) { maxOutputLength(131_070).maxStates(131_072) } }
        return listOf(
            LowMemoryCase("524,288 literals", AST_MEMORY) { outcomeOf("a".repeat(LONGEST_PATTERN / 2)) },
            LowMemoryCase("1,048,576 literals", AST_MEMORY) { outcomeOf("a".repeat(LONGEST_PATTERN)) },
            LowMemoryCase("524,288 repeats", AST_MEMORY) { outcomeOf("a?".repeat(LONGEST_PATTERN / 2)) },
            LowMemoryCase("1,048,576 branches", AST_MEMORY) { outcomeOf("|".repeat(LONGEST_PATTERN)) },
            LowMemoryCase("1,048,572 quoted literals", AST_MEMORY) { outcomeOf("\\Q${"a".repeat(LONGEST_PATTERN - 4)}\\E") },
            LowMemoryCase("349,525 classes", AST_MEMORY) { outcomeOf("[a]".repeat(LONGEST_PATTERN / 3)) },
            LowMemoryCase("200,000 different negated classes", AST_MEMORY) { outcomeOf(negatedPairs(200_000, characters = 700)) },
            LowMemoryCase("100,000 equal classes", "compiled") { outcomeOf("[ab]".repeat(100_000)) },
            LowMemoryCase("36,000 groups with branches", "compiled") { outcomeOf("(a|b)".repeat(36_000)) },
        )
    }

    private fun nestedClasses(): List<LowMemoryCase> {
        val deseret = Character.toString(0x10400)
        return listOf(
            LowMemoryCase("250,000 letters that ignore case", "compiled") { compiled("(?iu)[${deseret.repeat(250_000)}&&\\pL]") },
            LowMemoryCase("50,000 ranges that ignore case", "compiled") {
                compiled("(?iu)[${"\\x{10400}-\\x{10405}".repeat(50_000)}&&\\pL]")
            },
            LowMemoryCase("50,000 classes that ignore case", DEFAULT_WORK_LIMIT) {
                compiled("(?iu)[${"[$deseret\\x{10402}]".repeat(50_000)}&&\\pL]")
            },
            LowMemoryCase("40,000 equal intersections", DEFAULT_WORK_LIMIT) { compiled("[${"[\\pL&&[$deseret]]".repeat(40_000)}&&\\p{IsGreek}]") },
            LowMemoryCase("10,000 different intersections", RANGE_MEMORY) { compiled("[${intersections(10_000, "\\pL")}&&\\p{IsGreek}]") },
        )
    }

    private fun manyRanges(): List<LowMemoryCase> {
        val outcomeOf = { pattern: String -> compiled(pattern) { customSpaceChars(isolatedCharacters(240_000, first = 0x10000)) } }
        return listOf(
            LowMemoryCase("240,000 unused space characters", "compiled") { outcomeOf("a") },
            LowMemoryCase("240,000 space characters", RANGE_INTERVALS) { outcomeOf("[\\s&&\\p{Co}]") },
            LowMemoryCase("all but 240,000 space characters", RANGE_INTERVALS) { outcomeOf("[\\S&&\\p{IsGreek}&&\\p{Lu}]") },
            LowMemoryCase("200,000 pairs of space classes", RANGE_INTERVALS) { outcomeOf("[${"\\s\\S".repeat(200_000)}&&\\pL]") },
            LowMemoryCase("5,000 different intersections with space", RANGE_INTERVALS) { outcomeOf("[${intersections(5_000, "\\S")}&&\\p{IsHan}]") },
        )
    }

    private fun automata(): List<LowMemoryCase> {
        val generate = { pattern: String -> compile(pattern) { maxOutputLength(1_000_000) }.generate() }
        val manyStates: RegexOptionsBuilder.() -> Unit = { charUniverse(CharUniverse.UNICODE).maxStates(65_536) }
        return listOf(
            LowMemoryCase("negated classes", NFA_TRANSITIONS) { compiled(negatedPairs(25_000, characters = 300), manyStates) },
            LowMemoryCase("negated classes after a boundary", NFA_TRANSITIONS) { compiled("\\b${negatedPairs(25_000, characters = 300)}", manyStates) },
            LowMemoryCase("negated classes in a lookahead", "compiled") { compiled("(?=${negatedPairs(25_000, characters = 300)})a", manyStates) },
            LowMemoryCase("optional copies in a lookahead", "c") { generate("(?=(?:a?b?){1000000})c") },
            LowMemoryCase("nested optional copies in a lookahead", "c") { generate("(?=(?:(?:a?){1000}b?){1000000})c") },
            LowMemoryCase("optional copies", NFA_TRANSITIONS) { generate("(?:a?b?){1000000}") },
            LowMemoryCase("optional copies of one character", NFA_STATES) { generate("(?:a?){1000000}") },
        )
    }

    private fun ambiguityChecks(): List<LowMemoryCase> {
        val options: RegexOptionsBuilder.() -> Unit = { maxOutputLength(200).maxStates(65_536) }
        return listOf(
            LowMemoryCase("5,500 branches with 74 first characters", "compiled") {
                compiled(MANY_MINTERMS + wideBranches { group, tails -> tails.joinToString("|") { tail -> "$group$tail" } }, options)
            },
            LowMemoryCase("5,500 branches with one first character", "compiled") {
                val branches = (0 until 5_500).joinToString("|") { i -> "a${'\u0500' + i % 75}[\u0100-\u0129]*${'\u0500' + i / 75}" }
                compiled(MANY_MINTERMS + branches, options)
            },
        )
    }

    private fun assertions(): List<LowMemoryCase> {
        val afterBoundary = lazy { compile("\\ba{65000}") { maxOutputLength(131_070) } }
        val betweenAnchors = lazy { compile("(?m)^a{65000}\\b") { maxOutputLength(131_070).maxStates(131_072) } }
        val behindLookahead = { count: Int, maxStates: Int -> compile("(?=.*b)[a-c]{$count}") { maxOutputLength(131_070).maxStates(maxStates) } }
        return listOf(
            LowMemoryCase("match after a boundary", "65000 characters") { lengthOf(afterBoundary.value.generate()) },
            LowMemoryCase("non-match after a boundary", "RegexLimitExceededException states 16384") {
                lengthOf(afterBoundary.value.generateNonMatching())
            },
            LowMemoryCase("match between anchors", "65000 characters") { lengthOf(betweenAnchors.value.generate()) },
            LowMemoryCase("non-match between anchors", "65000 characters") { lengthOf(betweenAnchors.value.generateNonMatching()) },
            LowMemoryCase("60,000 classes behind a lookahead", "RegexLimitExceededException productStates 200000") {
                lengthOf(behindLookahead(60_000, 200_000).generate())
            },
            LowMemoryCase("60,000 classes behind a lookahead with more states", "60000 characters") {
                lengthOf(behindLookahead(60_000, 1_000_000).generate())
            },
            LowMemoryCase("30,000 classes behind a lookahead", "30000 characters, 30000 characters") {
                bothLengths(behindLookahead(30_000, 200_000))
            },
        )
    }

    private fun equalLookaheads(): List<LowMemoryCase> {
        val lookaheads = "^" + "(?=.*$)".repeat(50_000)
        val generator = lazy { compileLong(lookaheads + LONG_BODY) }
        return listOf(
            LowMemoryCase("before 130,000 classes", "130000 characters") { lengthOf(compileLong("$lookaheads[a-z]{130000}").generate()) },
            LowMemoryCase("non-match", NFA_MEMORY) { lengthOf(generator.value.generateNonMatching()) },
            LowMemoryCase("match", "64007 characters") { lengthOf(generator.value.generate()) },
            LowMemoryCase("non-match after the match", NFA_MEMORY) { lengthOf(generator.value.generateNonMatching()) },
        )
    }

    private fun differentLookaheads(): List<LowMemoryCase> {
        // None of them rules out a string of up to 65,535 characters.
        val lookaheads = { count: Int -> "^" + (0 until count).joinToString("") { i -> "(?=.{0,${131_070 - i}}$)" } }
        return listOf(
            LowMemoryCase("25,000", "64007 characters, $NFA_MEMORY") { bothLengths(compileLong(lookaheads(25_000) + LONG_BODY)) },
            LowMemoryCase("50,000", NFA_MEMORY) { bothLengths(compileLong(lookaheads(50_000) + LONG_BODY)) },
            LowMemoryCase("10,000 before a short body", "100 characters, 100 characters") {
                bothLengths(compileLong("${lookaheads(10_000)}\\b[a-h]{100}"))
            },
        )
    }

    /** Unlike a maximum length, each of these has to be intersected with the body. */
    private fun lookaheadsForCharacters(): List<LowMemoryCase> {
        val lookaheads = { count: Int -> "^" + (0 until count).joinToString("") { i -> "(?!a{1}(?:${'\u4e00' + i}x))" } }
        return listOf(
            LowMemoryCase("15,000", GREATEST_WORK_LIMIT) { bothLengths(compileLong(lookaheads(15_000) + LONG_BODY)) },
            LowMemoryCase("20,000", NFA_MEMORY) { bothLengths(compileLong(lookaheads(20_000) + LONG_BODY)) },
        )
    }

    private fun complements(): List<LowMemoryCase> {
        val generatorOf = { classes: Int, maxStates: Int ->
            compile("[a-d]{$classes}|a1|b2|c3|d4") { maxOutputLength(131_070).maxStates(maxStates) }
        }
        val twoPeriods = lazy { compile("(a{701})*|(a{709})*") { maxStates(1_000_000) } }
        return listOf(
            LowMemoryCase("130,000 classes", "2 characters, RegexLimitExceededException states 16384") { bothLengths(generatorOf(130_000, 16_384)) },
            LowMemoryCase("130,000 classes with more states", "2 characters, $NFA_MEMORY") { bothLengths(generatorOf(130_000, 131_072)) },
            LowMemoryCase("80,000 classes", "2 characters, 2 characters") { bothLengths(generatorOf(80_000, 131_072)) },
            LowMemoryCase("lengths of two periods", "[701, 709, 1402, 1418]") {
                twoPeriods.value.withLength(1, 1_500).values().map(String::length).toList().toString()
            },
            LowMemoryCase("non-match of two periods", NFA_MEMORY) { lengthOf(twoPeriods.value.generateNonMatching()) },
        )
    }

    private fun walks(): List<LowMemoryCase> {
        val generatorOf = { pattern: String, length: Int ->
            compile(pattern) { maxOutputLength(length).maxStates(1_000_000) }.withLength(length, length)
        }
        val firstOf = { pattern: String, length: Int -> lengthOf(generatorOf(pattern, length).values().first()) }
        return listOf(
            LowMemoryCase("one state", "1000000 characters") { firstOf("a*", 1_000_000) },
            LowMemoryCase("two states", "1000000 characters") { firstOf("(ab)*", 1_000_000) },
            LowMemoryCase("surrogate pairs", "1000000 characters") { firstOf("[\\x{1F600}-\\x{1F64F}]*", 1_000_000) },
            LowMemoryCase("a long tail behind 65,537 states", "830000 characters") { firstOf("[a-d]{65537}a*|a1|b2|c3|d4", 830_000) },
            LowMemoryCase("2,000 sets of states", "2000 characters") { firstOf("(a{1,3}){1000}", 2_000) },
            LowMemoryCase("5,000 sets of states by index", WALK_MEMORY) { lengthOf(generatorOf("(a{1,3}){2500}", 5_000).generateAt(0L)) },
        )
    }

    private fun iterators(): List<LowMemoryCase> = LimitCases.WALKS_PAST_THE_MEMORY_LIMIT.map { iteration ->
        LowMemoryCase(iteration.toString(), List(3) { iteration.outcome }.toString()) { iteration.retry().toString() }
    }

    private fun randomChoice(): List<LowMemoryCase> {
        val pattern = MANY_MINTERMS + wideBranches { group, tails -> tails.joinToString("|", prefix = "$group(?:", postfix = ")") }
        val generator = lazy {
            compile(pattern) { maxPatternLength(65_536).maxOutputLength(200).maxStates(65_536).selection(SelectionMode.Random(42L)) }
        }
        val matching = { value: String -> "${value.length} characters, matching=${Regex(pattern).matches(value)}" }
        return listOf(
            LowMemoryCase("50 characters", "50 characters, matching=true") { matching(generator.value.withLength(50, 50).generate()) },
            LowMemoryCase("50 characters by index", "50 characters, matching=true") { matching(generator.value.withLength(50, 50).generateAt(7L)) },
            LowMemoryCase("120 characters", GREATEST_WORK_LIMIT) { matching(generator.value.withLength(120, 120).generate()) },
            LowMemoryCase("120 characters by index", GREATEST_WORK_LIMIT) { matching(generator.value.withLength(120, 120).generateAt(7L)) },
        )
    }

    /** Eight threads use a new generator at the same moment, so whatever it computes lazily is computed under contention. */
    private fun eightThreads(): List<LowMemoryCase> {
        val outcomes = { use: (Deregex, thread: Int) -> String ->
            List(10) {
                val generator = compile("[a-h]{60000}|a1|b2|c3|d4|e5|f6|g7|h8") { maxOutputLength(65_536).maxStates(131_072) }
                TestThreads.race(8) { thread -> describe { use(generator, thread) } }
            }.flatten().groupingBy { outcome -> outcome }.eachCount().toSortedMap(reverseOrder()).toString()
        }
        return listOf(
            LowMemoryCase("matches", "{a1=80}") { outcomes { generator, _ -> generator.generate() } },
            LowMemoryCase("matches and non-matches", "{a1=40, $NFA_MEMORY=40}") {
                outcomes { generator, thread -> if (thread % 2 == 0) generator.generate() else generator.generateNonMatching() }
            },
        )
    }

    /** The first patterns of a JVM that ignore case, one for each dialect. */
    private fun caseFolding(): List<LowMemoryCase> = listOf(
        LowMemoryCase("two threads", "[[a, A], [a, A]]") {
            TestThreads.race(2) { thread ->
                val (pattern, dialect) = if (thread == 0) "(?iu)a" to RegexDialect.JAVA else "^(?i:a)$" to RegexDialect.ECMA_262
                compile(pattern) { dialect(dialect) }.values().toList()
            }.toString()
        },
        LowMemoryCase("syntax error after them", "RegexSyntaxException@6: Unclosed group") { compiled("(?iu)a(") },
    )

    /** Patterns of the greatest nesting. Each one is the first pattern of its JVM, because interpreted code takes the most stack. */
    private fun deepestNesting(): Map<String, List<LowMemoryCase>> {
        val lookahead = "(?=${"(?:a|b".repeat(DEPTH - 1)}c${"+)".repeat(DEPTH - 1)})"
        val optionals = "a${"(?:a|b".repeat(DEPTH)}c${")?".repeat(DEPTH)}a"
        val substring: RegexOptionsBuilder.() -> Unit = { matchMode(MatchMode.SUBSTRING) }
        return listOf(
            LowMemoryCase("two equal lookaheads", "a, $DEFAULT_WORK_LIMIT") { bothValues("$lookahead${lookahead}a") },
            // Comparing the lookaheads takes less stack than the rest, so it only overflows below a caller that has used some.
            LowMemoryCase("two equal lookaheads below 400 frames", "a, $DEFAULT_WORK_LIMIT") {
                belowFrames(400) { bothValues("$lookahead${lookahead}a") }
            },
            LowMemoryCase("repeats of branches", "a, $DEFAULT_WORK_LIMIT") { bothValues("(?:a|b".repeat(DEPTH) + "c" + "+)".repeat(DEPTH)) },
            LowMemoryCase("one repeat around branches", "a, b") { bothValues("(?:a|b".repeat(DEPTH) + "c" + ")".repeat(DEPTH - 1) + ")+") },
            LowMemoryCase("branches in a substring", "a, b") { bothValues("(?:a|b*".repeat(DEPTH) + "c" + ")".repeat(DEPTH), substring) },
            LowMemoryCase("optional branches after a lookahead", "aa, ab") { bothValues("(?=a[ab])$optionals") },
            LowMemoryCase("optional branches in a substring", "aa, ab") { bothValues(optionals, substring) },
        ).associate { case -> case.description to listOf(LowMemoryCase(case.description, case.outcome) { belowFrames(100, case.use) }) }
    }

    private fun belowFrames(frames: Int, action: () -> String): String = if (frames == 0) action() else belowFrames(frames - 1, action)

    private fun bothValues(pattern: String, configure: RegexOptionsBuilder.() -> Unit = {}): String {
        val generator = compile(pattern, configure)
        return listOf({ generator.generate() }, { generator.generateNonMatching() }).joinToString { use -> describe(use) }
    }

    private fun compiled(pattern: String, configure: RegexOptionsBuilder.() -> Unit = {}): String {
        compile(pattern) { maxPatternLength(LONGEST_PATTERN).configure() }
        return "compiled"
    }

    private fun compileLong(pattern: String): Deregex =
        compile(pattern) { maxPatternLength(LONGEST_PATTERN).maxOutputLength(131_070).maxStates(131_072) }

    private fun lengthOf(value: String): String = "${value.length} characters"

    private fun bothLengths(generator: Deregex): String =
        listOf({ generator.generate() }, { generator.generateNonMatching() }).joinToString { use -> describe { lengthOf(use()) } }

    /** [count] different classes `[^xy]`, in which only [characters] characters occur. */
    private fun negatedPairs(count: Int, characters: Int): String = (0 until characters).asSequence()
        .flatMap { i -> (i + 1 until characters).asSequence().map { j -> "[^${'\u4e00' + i}${'\u4e00' + j}]" } }
        .take(count)
        .joinToString("")

    private fun intersections(count: Int, set: String): String = buildString {
        for (i in 0 until count) append("[$set&&").appendCodePoint(0x20000 + 2 * i).append(']')
    }

    /** Branches that split U+0100..U+0129 into 42 characters with transitions of their own. */
    private val MANY_MINTERMS: String get() = (0 until 42).joinToString("") { i -> "${'\u0200' + i}${'\u0100' + i}|" }

    /** 5,500 branches of two characters and a repeated class. [joined] joins up to 75 of them that share the first character. */
    private fun wideBranches(joined: (first: Char, tails: List<String>) -> String): String =
        (0 until 5_500).chunked(75).withIndex().joinToString("|") { (group, branches) ->
            joined('\u0400' + group, branches.indices.map { i -> "${'\u0500' + i}[\u0100-\u0129]*" })
        }
}
