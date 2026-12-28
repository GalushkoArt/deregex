package art.galushko.deregex

import art.galushko.deregex.internal.compiler.AutomatonCompiler
import art.galushko.deregex.internal.compiler.CompiledPattern
import art.galushko.deregex.internal.generation.GenerationContext
import art.galushko.deregex.internal.generation.LazyComplement
import art.galushko.deregex.internal.generation.RandomSampler
import art.galushko.deregex.internal.generation.ShortlexUnranker
import art.galushko.deregex.internal.generation.ShortlexWalk
import art.galushko.deregex.internal.generation.StringCounter
import art.galushko.deregex.internal.generation.StringIterator
import art.galushko.deregex.internal.limits.WorkBudget

/**
 * Generates strings that match a regular expression, and strings that do not.
 *
 * ```kotlin
 * val code = Deregex.compile("[A-Z]{2}-[0-9]{4}")
 * code.generate()            // "AA-0000"
 * code.generateAt(1)         // "AA-0001"
 * code.generateNonMatching() // "aaaaaaa"
 * code.cardinality()         // Exact(count=6760000)
 * ```
 *
 * The strings of a generator are the strings that match its pattern, that use only characters which
 * [RegexOptions.charUniverse] allows, and whose length is within [RegexOptions.maxOutputLength] and the bounds of
 * [withLength]. Every length in this class is a number of UTF-16 code units, like [String.length].
 *
 * The same pattern, options and index always give the same string. An instance never changes, so threads can share it.
 *
 * Compiling is the expensive step. If you need several strings for one pattern, keep the instance. Every operation is
 * limited in work and memory, and throws [RegexLimitExceededException] when it reaches a limit.
 */
public class Deregex private constructor(
    private val compiled: CompiledPattern,
    private val complement: LazyComplement,
    /** Lengths that [withLength] allows. */
    private val allowedLengths: IntRange,
) {
    /**
     * Kotlin adds a public constructor to the class file for the private one that the companion object calls. That is why
     * [compile] calls this one, which has no parameter of an internal type.
     */
    private constructor(pattern: String, options: RegexOptions) : this(AutomatonCompiler.compile(pattern, options))

    private constructor(compiled: CompiledPattern) : this(compiled, LazyComplement(compiled), 0..compiled.options.maxOutputLength)

    /** Lengths that a generated string can have. */
    private val lengths: IntRange = compiled.language.matchLengths.let { matching ->
        maxOf(allowedLengths.first, matching.first)..minOf(allowedLengths.last, matching.last)
    }

    @Volatile
    private var cachedCardinality: Cardinality? = null

    /** The regular expression, as it was given to [compile]. */
    public val pattern: String
        get() = compiled.pattern

    /** The options that were given to [compile]. */
    public val options: RegexOptions
        get() = compiled.options

    /** Length of the shortest string, or `null` if there is no string. */
    public val minLength: Int? = compiled.lengths.firstIn(lengths)

    /** Length of the longest string, or `null` if there is no string. */
    public val maxLength: Int? = compiled.lengths.lastIn(lengths)

    /**
     * Returns a generator for the strings of this pattern that have at least [min] and at most [max] UTF-16 code units.
     *
     * The result shares the compiled pattern with this instance, so the call is cheap. It replaces the bounds of an earlier
     * call. `null` stands for no bound.
     *
     * @throws IllegalArgumentException if a bound is negative or larger than [RegexOptions.maxOutputLength], or if [min] is
     * larger than [max]
     */
    @JvmOverloads
    public fun withLength(min: Int? = null, max: Int? = null): Deregex {
        val range = 0..options.maxOutputLength
        require(min == null || min in range) { "min must be in $range, was $min" }
        require(max == null || max in range) { "max must be in $range, was $max" }
        require(min == null || max == null || min <= max) { "min ($min) must not be greater than max ($max)" }
        return Deregex(compiled, complement, (min ?: range.first)..(max ?: range.last))
    }

    /**
     * Counts the different strings. The first call does the work, later calls return the same result.
     *
     * [RegexOptions.selection] does not matter here.
     */
    public fun cardinality(): Cardinality =
        cachedCardinality ?: StringCounter(GenerationContext(compiled, lengths)).countStrings().also { counted ->
            cachedCardinality = counted
        }

    /**
     * Returns the string with index 0. In [SelectionMode.Sequential] it is the shortest string, and the first one in the
     * order of [RegexOptions.charOrdering] if several have that length.
     *
     * @throws UnsatisfiablePatternException if there is no string
     * @throws RegexLimitExceededException if the search reaches a limit
     */
    public fun generate(): String = generateAt(0L)

    /**
     * Returns the string with index 0, or `null` if there is no string.
     *
     * @throws RegexLimitExceededException if the search reaches a limit
     */
    public fun generateOrNull(): String? = if (minLength == null) null else generateAt(0L)

    /**
     * Returns the string with the given [index]. [RegexOptions.selection] decides which string that is.
     *
     * The strings before the index are not generated, unless [cardinality] is unknown because of
     * [CardinalityUnknownReason.STATE_LIMIT_EXCEEDED]. For such a pattern [SelectionMode.Sequential] has to go through all
     * strings before the index, and [values] is the better way to get many of them.
     *
     * @throws IndexOutOfBoundsException if [index] is negative, or if there are not that many strings in
     * [SelectionMode.Sequential]
     * @throws UnsatisfiablePatternException if there is no string
     * @throws RegexLimitExceededException if the search reaches a limit
     */
    public fun generateAt(index: Long): String {
        if (index < 0L) {
            throw IndexOutOfBoundsException("Index must be non-negative, was $index")
        }
        if (minLength == null) {
            throw UnsatisfiablePatternException.create(pattern, "no string with a length in $allowedLengths and allowed characters matches")
        }
        val context = GenerationContext(compiled, lengths)
        val value = when (val selection = options.selection) {
            is SelectionMode.Random -> RandomSampler(context, selection.seed).sampleAt(index)
            is SelectionMode.Sequential -> stringAt(context, index)
        }
        return value ?: throw IndexOutOfBoundsException("There is no matching string with index $index")
    }

    private fun stringAt(context: GenerationContext, index: Long): String? {
        if (!compiled.language.isAmbiguous) {
            return ShortlexUnranker(context).stringAt(index)
        }
        val walk = ShortlexWalk(context)
        return if (walk.skip(index)) walk.next() else null
    }

    /**
     * Returns the strings with the indices 0, 1, 2 and so on, computed one by one while you iterate.
     *
     * In [SelectionMode.Sequential] the sequence ends after the last string. In [SelectionMode.Random] it goes on until you
     * stop, unless there is no string at all. You can iterate over the sequence several times.
     *
     * Each string has its own limit on work. If one of them reaches it, `next()` or `hasNext()` throws
     * [RegexLimitExceededException], and so does every later call on that iterator.
     *
     * In Java, use `values().iterator()`.
     */
    public fun values(): Sequence<String> {
        if (minLength == null) {
            return emptySequence()
        }
        return when (options.selection) {
            is SelectionMode.Sequential -> Sequence(::iterateInOrder)
            is SelectionMode.Random -> Sequence(::iterateAtRandom)
        }
    }

    private fun iterateInOrder(): Iterator<String> {
        val context = GenerationContext(compiled, lengths)
        val walk by lazy(LazyThreadSafetyMode.NONE) { ShortlexWalk(context) }
        return StringIterator {
            context.workBudget.restart()
            walk.next()
        }
    }

    private fun iterateAtRandom(): Iterator<String> {
        var index = 0L
        return StringIterator { generateAt(index++) }
    }

    /**
     * Returns a string that does not match the pattern, with a length within [RegexOptions.maxOutputLength] and the bounds
     * of [withLength]. The result is always the same string.
     *
     * If possible, its length lies between [minLength] and [maxLength], so that the string looks like valid input. The
     * empty string is the last resort.
     *
     * @throws UnsatisfiablePatternException if every string with an allowed length matches
     * @throws RegexLimitExceededException if the search reaches a limit
     */
    public fun generateNonMatching(): String = generateNonMatchingOrNull()
        ?: throw UnsatisfiablePatternException.create(
            pattern,
            "every string with a length in $allowedLengths matches",
        )

    /**
     * Returns the same string as [generateNonMatching], or `null` if every string with an allowed length matches.
     *
     * @throws RegexLimitExceededException if the search reaches a limit
     */
    public fun generateNonMatchingOrNull(): String? {
        val workBudget = WorkBudget(pattern, compiled.limits.maxWorkSteps)
        val matchingLengths = if (minLength == null || maxLength == null) IntRange.EMPTY else minLength..maxLength
        return complement.get(workBudget).firstString(allowedLengths, matchingLengths, workBudget)
    }

    /**
     * Estimates how much memory this instance keeps, for example to limit the size of a cache.
     *
     * The estimate can change between versions. It grows once, when the first non-matching string is generated.
     */
    public fun estimatedMemoryBytes(): Long = compiled.estimatedBytes() + complement.estimatedBytes()

    public companion object {
        /**
         * Compiles [pattern], so that strings can be generated for it.
         *
         * @throws RegexSyntaxException if the pattern is not valid in the chosen dialect
         * @throws UnsupportedRegexFeatureException if the pattern uses a feature that this library does not support
         * @throws RegexLimitExceededException if the pattern is too large or too complex
         */
        @JvmStatic
        @JvmOverloads
        public fun compile(
            pattern: String,
            options: RegexOptions = RegexOptions.DEFAULT,
        ): Deregex = Deregex(pattern, options)
    }
}
