package art.galushko.deregex.internal.normalizer

import art.galushko.deregex.internal.charset.CodePointRangeSet
import art.galushko.deregex.internal.parser.AstMemory
import art.galushko.deregex.internal.parser.RegexAst
import art.galushko.deregex.internal.parser.nodes
import java.util.Collections
import java.util.IdentityHashMap

/**
 * A lookahead at the start of the input or a lookbehind at its end. The whole input has to match [body] with any text
 * behind or before it, or must not if it is not [positive].
 */
internal class PinnedLookaround(
    val body: RegexAst,
    val positive: Boolean,
    val lookahead: Boolean,
)

/** A pattern in normal form, split into what becomes one automaton each. */
internal class NormalizedPattern(
    /** The pattern without the [lookarounds]. */
    val body: RegexAst,
    /** Further conditions on the whole input. */
    val lookarounds: List<PinnedLookaround>,
) {
    /** Whether an atom that every match needs has no characters, so that nothing matches. */
    val isEmptyLanguage: Boolean
        get() = body === RegexAst.CharAtom.EMPTY_LANGUAGE

    /** Estimated memory of the trees and their character sets. */
    fun retainedBytes(): Long {
        val roots = lookarounds.map { lookaround -> lookaround.body } + body
        val nodes = roots.asSequence().flatMap { root -> root.nodes() }
        // Atoms share sets, for example all atoms of one literal.
        val sets = Collections.newSetFromMap(IdentityHashMap<CodePointRangeSet, Boolean>())
        var bytes = lookarounds.size * AstMemory.NODE_BYTES
        for (node in nodes) {
            bytes += AstMemory.nodeBytes(node)
            if (node is RegexAst.CharAtom) {
                sets.add(node.semantic)
                sets.add(node.emission)
            }
        }
        return bytes + sets.sumOf { set -> SET_BYTES + set.retainedBytes }
    }

    private companion object {
        /** Set object and array header of a character set. */
        private const val SET_BYTES: Long = 40L
    }
}
