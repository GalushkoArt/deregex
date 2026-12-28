package art.galushko.deregex.internal.automaton

import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.charset.BuiltInCharClasses
import java.util.BitSet

/**
 * The texts that can come before a position, grouped into contexts that the assertions of a pattern cannot tell apart.
 * If `\b` is the only assertion, there is one context for the texts that end in a word character and one for the rest.
 *
 * A context is represented by one of its texts. Context [START] holds the empty text.
 */
internal class LeftContexts(
    private val ctx: CompileContext,
    private val needs: AssertionNeeds,
    private val alphabet: MintermAlphabet,
) {
    private val contexts = ArrayList<LeftContext>()
    private val idsByFacts = HashMap<BitSet, Int>()

    /** For each minterm the context behind it, for texts that had a base before it and for those that had none. */
    private val nextWithBase: IntArray
    private val nextWithoutBase: IntArray

    init {
        // Only combining marks make a difference between texts with and without a base.
        val tracksBase = needs.javaWords && alphabet.firstCodePoints.any(BuiltInCharClasses.ALL_MN::contains)
        idOf(LeftContext(AssertionTester.NO_CHARACTER, hasBase = false))
        nextWithoutBase = contextsBehindMinterms(tracksBase, hadBase = false)
        val hasTextsWithBase = contexts.any { context -> context.hasBase }
        nextWithBase = if (hasTextsWithBase) contextsBehindMinterms(tracksBase, hadBase = true) else nextWithoutBase
    }

    operator fun get(id: Int): LeftContext = contexts[id]

    /** Context of the texts that consist of one from context [id] and a character of [minterm]. */
    fun after(id: Int, minterm: Int): Int = (if (contexts[id].hasBase) nextWithBase else nextWithoutBase)[minterm]

    private fun contextsBehindMinterms(tracksBase: Boolean, hadBase: Boolean): IntArray = IntArray(alphabet.size) { minterm ->
        ctx.workBudget.charge(1L + needs.setsBefore.size)
        val codePoint = alphabet.firstCodePoints[minterm]
        idOf(LeftContext(codePoint, hasBase = tracksBase && AssertionTester.hasBaseAfter(codePoint, hadBase)))
    }

    private fun idOf(context: LeftContext): Int = idsByFacts.getOrPut(factsAbout(context)) {
        ctx.checkLimit("leftContexts", contexts.size + 1L, ctx.limits.maxLeftContexts.toLong())
        contexts.add(context)
        contexts.size - 1
    }

    /** The answers to everything that the assertions ask about [context]. */
    private fun factsAbout(context: LeftContext): BitSet {
        val facts = BitSet()
        facts.set(0, needs.start && context.previous == AssertionTester.NO_CHARACTER)
        facts.set(1, needs.javaWords && AssertionTester.isJavaWordBefore(context))
        facts.set(2, context.hasBase)
        needs.setsBefore.forEachIndexed { i, set -> facts.set(FACTS_BESIDES_SETS + i, set.contains(context.previous)) }
        return facts
    }

    companion object {
        const val START: Int = 0
        private const val FACTS_BESIDES_SETS: Int = 3
    }
}
