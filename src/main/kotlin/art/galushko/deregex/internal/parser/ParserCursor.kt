package art.galushko.deregex.internal.parser

import art.galushko.deregex.RegexDialect
import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.RegexSyntaxException
import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.charset.RegexFlags
import art.galushko.deregex.internal.limits.RangeBudget
import art.galushko.deregex.internal.limits.WorkBudget

/** Use of a regex feature that is valid in the dialect but that the library cannot generate from. */
internal class UnsupportedFeature(
    val index: Int,
    val name: String,
)

/**
 * Position in the pattern together with the state that the parsers of groups, classes, escapes, and quantifiers share:
 * the inline flags in effect, the budgets, and what they learned about the pattern so far.
 */
internal class ParserCursor(val ctx: CompileContext) {
    val pattern: String = ctx.pattern
    val options: RegexOptions = ctx.options
    val isJava: Boolean = options.dialect == RegexDialect.JAVA
    val workBudget: WorkBudget = ctx.workBudget
    val rangeBudget: RangeBudget = ctx.rangeBudget
    val astMemory: AstMemory = AstMemory(pattern, ctx.limits.maxAstMemoryBytes, ctx.automatonBudget)
    val charSets: CharSetCache = CharSetCache(this)

    var pos: Int = 0
    var activeFlags: RegexFlags = RegexFlags.NONE

    /**
     * The leftmost unsupported feature. It is reported only after the whole pattern was read, because a syntax error
     * further to the right takes precedence.
     */
    var firstUnsupported: UnsupportedFeature? = null
        private set

    /**
     * Whether `java.util.regex` searches for this pattern code point by code point. Otherwise it goes through the
     * `char` values, and a match may start between the two halves of a surrogate pair.
     */
    var javaUsesSupplementarySearch: Boolean = isJava && pattern.any { ch -> Character.isSurrogate(ch) }

    fun isEof(): Boolean = pos >= pattern.length

    fun peek(offset: Int = 0): Char = pattern[pos + offset]

    fun hasRemaining(count: Int): Boolean = pos + count <= pattern.length

    fun advance(): Char = pattern[pos++]

    /** Moves behind [expected] if it comes next. */
    fun tryConsume(expected: Char): Boolean {
        val matches = !isEof() && peek() == expected
        if (matches) {
            pos++
        }
        return matches
    }

    /** Runs [read] and returns to the current position afterwards. */
    inline fun <T> lookAhead(read: () -> T): T {
        val start = pos
        val result = read()
        pos = start
        return result
    }

    /** Reads one code point, joining a surrogate pair. */
    fun readCodePoint(): Int {
        val start = pos
        return completeCodePoint(advance(), start)
    }

    /** Code point that starts with [first], which was read already. A lone surrogate is reported at [startIndex]. */
    fun completeCodePoint(first: Char, startIndex: Int): Int {
        if (Character.isHighSurrogate(first) && !isEof() && Character.isLowSurrogate(peek())) {
            return Character.toCodePoint(first, advance())
        }
        if (Character.isSurrogate(first)) {
            recordUnsupported(startIndex, "unpaired surrogate")
        }
        return first.code
    }

    fun chargeNode() {
        workBudget.charge(1L)
        astMemory.charge(AstMemory.NODE_BYTES)
    }

    /** Throws if groups and character classes may not be nested [depth] levels deep. */
    fun checkDepth(depth: Int) {
        if (depth > ctx.limits.maxAstDepth) {
            throw RegexLimitExceededException.create(pattern, "astDepth", ctx.limits.maxAstDepth.toLong())
        }
    }

    fun syntaxError(index: Int, detail: String): Nothing =
        throw RegexSyntaxException.create(pattern, index, detail)

    fun recordUnsupported(index: Int, feature: String) {
        val first = firstUnsupported
        if (first == null || index < first.index) {
            firstUnsupported = UnsupportedFeature(index, feature)
        }
    }
}
