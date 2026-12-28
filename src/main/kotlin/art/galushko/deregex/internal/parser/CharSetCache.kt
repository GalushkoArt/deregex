package art.galushko.deregex.internal.parser

import art.galushko.deregex.internal.charset.BuiltInCharClasses
import art.galushko.deregex.internal.charset.CaseFolding
import art.galushko.deregex.internal.charset.CodePointRangeSet
import art.galushko.deregex.internal.charset.RegexFlags
import art.galushko.deregex.internal.charset.UnicodeProperty
import art.galushko.deregex.internal.charset.UnicodePropertyResolver

/**
 * Builds the character sets of the atoms in one pattern and keeps them, so that a pattern pays only once for a set
 * that it uses many times.
 */
internal class CharSetCache(private val cursor: ParserCursor) {
    private val dots = HashMap<RegexFlags, AtomSets>()
    private val literals = HashMap<Literal, CodePointRangeSet>()
    private val shorthands = HashMap<Shorthand, AtomSets>()
    private val properties = HashMap<Property, AtomSets>()
    private val resolvedProperties = HashMap<String, CodePointRangeSet>()
    private val complements = HashMap<CodePointRangeSet, CodePointRangeSet>()
    private val universeIntersections = HashMap<CodePointRangeSet, CodePointRangeSet>()

    fun dot(): AtomSets = dots.getOrPut(cursor.activeFlags intersect DOT_FLAGS) {
        val semantic = BuiltInCharClasses.dotSet(cursor.options.dialect, cursor.activeFlags)
        AtomSets(semantic, intersectWithUniverse(semantic))
    }

    /** The code points that a literal [codePoint] matches under the case flags in effect. */
    fun literal(codePoint: Int): CodePointRangeSet =
        literals.getOrPut(Literal(codePoint, cursor.activeFlags intersect CASE_FLAGS)) {
            val folded = CaseFolding.foldSingle(codePoint, cursor.options.dialect, cursor.activeFlags)
            cursor.rangeBudget.reserve(folded.retainedBytes)
            cursor.astMemory.charge(LITERAL_ENTRY_BYTES)
            folded
        }

    /** The sets of `\d`, `\w`, `\s`, `\h`, `\v`, or their upper case complements. */
    fun shorthand(letter: Char): AtomSets =
        shorthands.getOrPut(Shorthand(letter, cursor.activeFlags intersect SHORTHAND_FLAGS)) { buildShorthand(letter) }

    /** The sets of `\p{...}`, or of `\P{...}` if [negated]. */
    fun property(property: UnicodeProperty, negated: Boolean): AtomSets {
        val flags = if (cursor.isJava) RegexFlags.NONE else cursor.activeFlags intersect RegexFlags.IGNORE_CASE
        return properties.getOrPut(Property(property.name, negated, flags)) {
            val positive = resolvedProperties.getOrPut(property.name) {
                cursor.workBudget.charge(UnicodePropertyResolver.SCAN_COST)
                UnicodePropertyResolver.shared.resolve(property)
            }
            val directed = if (negated) complement(positive) else positive
            val semantic = CaseFolding.foldRangeSet(directed, cursor.options.dialect, flags, cursor.rangeBudget)
            openClass(semantic, negated)
        }
    }

    fun complement(set: CodePointRangeSet): CodePointRangeSet = complements.getOrPut(set) {
        cursor.astMemory.charge(SET_ENTRY_BYTES)
        set.complement(cursor.rangeBudget)
    }

    fun intersectWithUniverse(set: CodePointRangeSet): CodePointRangeSet {
        if (set.isEmpty) {
            return CodePointRangeSet.EMPTY
        }
        return universeIntersections.getOrPut(set) {
            cursor.astMemory.charge(SET_ENTRY_BYTES)
            set.intersect(cursor.ctx.universe, cursor.rangeBudget)
        }
    }

    private fun buildShorthand(letter: Char): AtomSets {
        val dialect = cursor.options.dialect
        val negated = letter.isUpperCase()
        val positive = when (letter.lowercaseChar()) {
            'd' -> BuiltInCharClasses.digitSet(dialect, cursor.activeFlags)
            'w' -> BuiltInCharClasses.wordSet(dialect, cursor.activeFlags)
            's' -> BuiltInCharClasses.spaceSet(dialect, cursor.activeFlags, cursor.ctx.customSpace)
            'h' -> BuiltInCharClasses.JAVA_H_SPACE
            else -> BuiltInCharClasses.JAVA_V_SPACE
        }
        if (letter == 's' || letter == 'h' || letter == 'v') {
            return AtomSets.ofExplicit(positive)
        }
        val semantic = if (negated) complement(positive) else positive
        return openClass(semantic, negated)
    }

    /** Generates what the universe has of [semantic], or all of it if a class that is not [negated] would have nothing left. */
    private fun openClass(semantic: CodePointRangeSet, negated: Boolean): AtomSets {
        val inUniverse = intersectWithUniverse(semantic)
        return if (negated) {
            AtomSets(semantic, inUniverse)
        } else {
            AtomSets(semantic, emission = if (inUniverse.isEmpty) semantic else inUniverse, fallback = semantic)
        }
    }

    private data class Literal(val codePoint: Int, val flags: RegexFlags)

    private data class Shorthand(val letter: Char, val flags: RegexFlags)

    private data class Property(val name: String, val negated: Boolean, val flags: RegexFlags)

    private companion object {
        private val DOT_FLAGS: RegexFlags = RegexFlags.DOT_ALL + RegexFlags.UNIX_LINES
        private val CASE_FLAGS: RegexFlags = RegexFlags.IGNORE_CASE + RegexFlags.UNICODE_CASE
        private val SHORTHAND_FLAGS: RegexFlags = RegexFlags.UNICODE_CLASSES + RegexFlags.IGNORE_CASE

        /** Set object, array header, key, and hash table entry of one distinct literal. */
        private const val LITERAL_ENTRY_BYTES: Long = 112L

        /** Set object, array header, and hash table entry of a set derived from another. */
        private const val SET_ENTRY_BYTES: Long = 96L
    }
}
