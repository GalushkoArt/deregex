package art.galushko.deregex.internal.automaton

import art.galushko.deregex.RegexOptions
import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.charset.CodePointRangeSet
import art.galushko.deregex.internal.normalizer.PinnedLookaround
import art.galushko.deregex.internal.parser.RegexAst
import art.galushko.deregex.internal.parser.RegexParser
import art.galushko.deregex.internal.parser.nodes

/**
 * A pattern whose input can only have the characters in [domain], so that a test can list all short inputs. The alphabet
 * also tells apart what the [lookarounds] ask for, which are not part of the pattern.
 */
internal class SmallPattern(
    pattern: String,
    private val domain: String,
    options: RegexOptions = RegexOptions.DEFAULT,
    lookarounds: List<PinnedLookaround> = emptyList(),
) {
    val ctx: CompileContext = CompileContext(pattern, options)
    val body: RegexAst = RegexParser.parse(ctx).ast
    val needs: AssertionNeeds = AssertionNeeds.of(body, options.dialect)
    val domainSet: CodePointRangeSet = charSet(domain)
    val alphabet: MintermAlphabet = MintermAlphabet.build(
        ctx,
        domainSet,
        (lookarounds.map { lookaround -> lookaround.body } + body).flatMap { root ->
            atomSets(root) + AssertionNeeds.of(root, options.dialect).predicates
        },
    )

    fun compileWithGlushkov(): Automaton = GlushkovCompiler(ctx, alphabet, useSemantic = true).compile(body)

    fun compileWithAssertions(text: SurroundingText? = null): Automaton =
        AssertionCompiler(ctx, alphabet, needs, useSemantic = true).compile(body, text)

    /** The strings of up to [maxLength] characters that [automaton] accepts, the short ones first. */
    fun language(automaton: Automaton, maxLength: Int): List<String> {
        val characters = domain.codePoints().toArray().map { codePoint -> Character.toString(codePoint) }
        return generateSequence(listOf("")) { shorter -> shorter.flatMap { text -> characters.map { character -> text + character } } }
            .take(maxLength + 1)
            .flatten()
            .filter { text -> automaton.accepts(text, alphabet) }
            .toList()
    }

    private companion object {
        fun atomSets(root: RegexAst): List<CodePointRangeSet> =
            root.nodes().filterIsInstance<RegexAst.CharAtom>().map { atom -> atom.semantic }.toList()
    }
}

internal fun charSet(characters: String): CodePointRangeSet =
    CodePointRangeSet.ofPackedRanges(characters.codePoints().toArray().flatMap { codePoint -> listOf(codePoint, codePoint) }.toIntArray())

internal fun contextOf(options: RegexOptions = RegexOptions.DEFAULT): CompileContext = CompileContext("", options)

/** The edge from a state to another one that reads a minterm. */
internal data class Edge(val from: Int, val minterm: Int, val to: Int)

/** Automaton with the states `0 until numStates`. The edges have to be sorted. */
internal fun automatonOf(numStates: Int, initial: List<Int>, accepting: Set<Int>, vararg edges: Edge): Automaton = Automaton(
    initialStates = initial.toIntArray(),
    accepting = BooleanArray(numStates) { state -> state in accepting },
    outOffsets = IntArray(numStates + 1) { state -> edges.count { edge -> edge.from < state } },
    outMinterms = edges.map { edge -> edge.minterm }.toIntArray(),
    outTargets = edges.map { edge -> edge.to }.toIntArray(),
)

internal fun Automaton.edges(): List<Edge> = (0 until numStates).flatMap { state ->
    (outOffsets[state] until outOffsets[state + 1]).map { edge -> Edge(state, outMinterms[edge], outTargets[edge]) }
}

internal fun Automaton.acceptingStates(): List<Int> = (0 until numStates).filter { state -> accepting[state] }

private fun Automaton.accepts(text: String, alphabet: MintermAlphabet): Boolean {
    val lastStates = text.codePoints().toArray().fold(initialStates.toSet()) { states, codePoint ->
        val minterm = alphabet.minterms.indexOfFirst { minterm -> minterm.contains(codePoint) }
        edges().filter { edge -> edge.from in states && edge.minterm == minterm }.map { edge -> edge.to }.toSet()
    }
    return lastStates.any { state -> accepting[state] }
}
