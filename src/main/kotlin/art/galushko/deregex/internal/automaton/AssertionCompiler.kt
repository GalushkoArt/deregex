package art.galushko.deregex.internal.automaton

import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.collections.IntBuffer
import art.galushko.deregex.internal.collections.IntPair
import art.galushko.deregex.internal.collections.StateSet
import art.galushko.deregex.internal.parser.RegexAst

/**
 * Compiles patterns with assertions. It builds an [AssertionGraph] and turns it into an automaton without assertions.
 *
 * Whether an assertion holds depends on the text before it and on the next character. A state of the automaton
 * therefore stands for three things: a node of the graph, the context to its left, and what the assertions so far allow
 * the rest of the input to be. For each state and each minterm, the search follows the edges that read nothing, tests
 * the assertions on them, and then takes the edges that read the minterm.
 */
internal class AssertionCompiler(
    private val ctx: CompileContext,
    private val alphabet: MintermAlphabet,
    private val needs: AssertionNeeds,
    private val useSemantic: Boolean,
) {
    /** The pattern has to match the whole input if there is no [text] around it. */
    fun compile(body: RegexAst, text: SurroundingText?): Automaton {
        val graph = AssertionGraph(ctx)
        val builder = ThompsonBuilder(ctx, graph, useSemantic)
        val match = builder.build(body)
        return StateSearch(graph, if (text == null) match else builder.surround(match, text)).run()
    }

    private inner class StateSearch(private val graph: AssertionGraph, private val whole: AssertionGraph.Fragment) {
        private val contexts = LeftContexts(ctx, needs, alphabet)
        private val tester = AssertionTester(ctx.options.dialect)
        private val states = DiscoveredStates(ctx, "nfaStates", ctx.limits.maxNfaStates)
        private val builder = AutomatonBuilder(ctx)

        /** The nodes that can be reached without reading, each packed with what is allowed behind it. */
        private val closure = StateSet(pack(graph.nodeCount, RestOfInput.ANYTHING), ctx.automatonBudget)

        /** Whether [closure] is complete and would be the same for every next character. */
        private var closureFitsEveryNext: Boolean = false
        private val targets = IntBuffer()

        /** Releases the graph before the automaton is put together. */
        fun run(): Automaton {
            stateId(whole.start, LeftContexts.START, RestOfInput.ANYTHING)
            var next = 0
            while (next < states.size) {
                ctx.workBudget.charge(1L)
                addState(states[next++])
            }
            graph.release()
            states.release()
            closure.release()
            return builder.build(initialStates = intArrayOf(0))
        }

        private fun addState(state: IntPair) {
            val contextId = numberIn(state.second)
            val rest = restIn(state.second)
            builder.startState(accepts = close(state.first, rest, contexts[contextId], AssertionTester.NO_CHARACTER))
            if (rest == RestOfInput.NOTHING) {
                return
            }
            for (minterm in 0 until alphabet.size) {
                if (closureFitsEveryNext) {
                    ctx.workBudget.charge(closure.size.toLong())
                } else {
                    close(state.first, rest, contexts[contextId], alphabet.firstCodePoints[minterm])
                }
                addEdges(minterm, contexts.after(contextId, minterm))
            }
        }

        /**
         * Fills [closure] with what can be reached from [node] without reading if [next] is the next character. At the
         * end of the input, only the end of the graph matters, so the search stops there and returns `true`.
         */
        private fun close(node: Int, rest: RestOfInput, left: LeftContext, next: Int): Boolean {
            ctx.workBudget.charge(1L)
            closureFitsEveryNext = true
            closure.clear()
            closure.add(pack(node, rest))
            var i = 0
            while (i < closure.size) {
                val reached = numberIn(closure.getAt(i))
                val restSoFar = restIn(closure.getAt(i++))
                if (next == AssertionTester.NO_CHARACTER && reached == whole.end) {
                    closureFitsEveryNext = false
                    return true
                }
                graph.forEachEdge(reached) { target, label ->
                    if (label == null) {
                        ctx.workBudget.charge(1L)
                        closure.add(pack(target, restSoFar))
                    } else if (label !is RegexAst.CharAtom) {
                        ctx.workBudget.charge(1L)
                        closureFitsEveryNext = false
                        tester.test(label, left, next)?.let { allowed -> closure.add(pack(target, maxOf(restSoFar, allowed))) }
                    }
                }
            }
            return false
        }

        /** Adds the edges that read [minterm] from the nodes in [closure] and lead to the context [contextId]. */
        private fun addEdges(minterm: Int, contextId: Int) {
            val codePoint = alphabet.firstCodePoints[minterm]
            targets.clear()
            for (i in 0 until closure.size) {
                val rest = restIn(closure.getAt(i)).after(codePoint) ?: continue
                graph.forEachEdge(numberIn(closure.getAt(i))) { target, label ->
                    if (label is RegexAst.CharAtom && label.codePoints(useSemantic).contains(codePoint)) {
                        targets.add(stateId(target, contextId, rest))
                    }
                }
            }
            targets.sortDistinct()
            for (i in 0 until targets.size) {
                builder.addEdge(minterm, targets.getAt(i))
            }
        }

        private fun stateId(node: Int, contextId: Int, rest: RestOfInput): Int = states.idOf(IntPair(node, pack(contextId, rest)))
    }

    private companion object {
        val RESTS: Array<RestOfInput> = RestOfInput.entries.toTypedArray()

        /** Puts the [number] of a node or a context and what is allowed behind it into one `Int`. */
        fun pack(number: Int, rest: RestOfInput): Int = number * RESTS.size + rest.ordinal

        fun numberIn(packed: Int): Int = packed / RESTS.size

        fun restIn(packed: Int): RestOfInput = RESTS[packed % RESTS.size]
    }
}
