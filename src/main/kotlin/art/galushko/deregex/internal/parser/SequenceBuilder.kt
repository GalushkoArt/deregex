package art.galushko.deregex.internal.parser

/**
 * Collects the items of one branch.
 *
 * `java.util.regex` compares a run of two or more literals in one piece, by slightly different rules than a lone
 * literal. The builder tracks these runs to reproduce the differences.
 */
internal class SequenceBuilder(private val cursor: ParserCursor) {
    private val items = ArrayList<RegexAst>()

    /** Length and first code point of the run of literals at the end of [items]. */
    private var runLength: Int = 0
    private var runStart: Int = 0

    fun add(node: RegexAst) {
        endLiteralRun()
        items.add(node)
    }

    fun addQuantifiedLiteral(codePoint: Int, node: RegexAst) {
        add(node)
        noteLoneLiteral(codePoint)
    }

    fun addLiteral(codePoint: Int, atom: RegexAst.CharAtom) {
        when (runLength) {
            0 -> runStart = codePoint
            1 -> items[items.lastIndex] = atomInRun(runStart, items.last() as RegexAst.CharAtom)
        }
        items.add(if (runLength == 0) atom else atomInRun(codePoint, atom))
        runLength++
    }

    /** Has to be called while the flags of the run are still in effect. */
    fun endLiteralRun() {
        if (runLength == 1) {
            noteLoneLiteral(runStart)
        }
        runLength = 0
    }

    fun build(): RegexAst {
        endLiteralRun()
        return when (items.size) {
            0 -> RegexAst.Empty
            1 -> items.single()
            else -> {
                cursor.astMemory.charge(AstMemory.LIST_NODE_BYTES)
                RegexAst.Sequence(items.toList())
            }
        }
    }

    /** With `(?iu)`, `ß` in a run matches what the capital `ẞ` matches. */
    private fun atomInRun(codePoint: Int, atom: RegexAst.CharAtom): RegexAst.CharAtom {
        if (codePoint != SMALL_SHARP_S || !isJavaUnicodeCaseInsensitive()) {
            return atom
        }
        val set = cursor.charSets.literal(CAPITAL_SHARP_S)
        return RegexAst.CharAtom(semantic = set, emission = set, startIndex = atom.startIndex)
    }

    private fun noteLoneLiteral(codePoint: Int) {
        val isSupplementary = cursor.isJava && codePoint > BMP_MAX
        val hasCaseVariants = Character.toUpperCase(codePoint) != codePoint || Character.toLowerCase(codePoint) != codePoint
        if (isSupplementary || (hasCaseVariants && isJavaUnicodeCaseInsensitive())) {
            cursor.javaUsesSupplementarySearch = true
        }
    }

    private fun isJavaUnicodeCaseInsensitive(): Boolean =
        cursor.isJava && cursor.activeFlags.ignoresCase && cursor.activeFlags.hasUnicodeCase

    private companion object {
        private const val BMP_MAX: Int = 0xFFFF
        private const val SMALL_SHARP_S: Int = 0x00DF
        private const val CAPITAL_SHARP_S: Int = 0x1E9E
    }
}
