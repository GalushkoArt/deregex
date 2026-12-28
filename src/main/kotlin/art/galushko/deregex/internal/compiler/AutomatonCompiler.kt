package art.galushko.deregex.internal.compiler

import art.galushko.deregex.MatchMode
import art.galushko.deregex.RegexDialect
import art.galushko.deregex.RegexLimitExceededException
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.internal.CompileContext
import art.galushko.deregex.internal.automaton.Ambiguity
import art.galushko.deregex.internal.automaton.AmbiguityChecker
import art.galushko.deregex.internal.automaton.AssertionCompiler
import art.galushko.deregex.internal.automaton.AssertionNeeds
import art.galushko.deregex.internal.automaton.Automaton
import art.galushko.deregex.internal.automaton.GlushkovCompiler
import art.galushko.deregex.internal.automaton.LengthBoundAutomaton
import art.galushko.deregex.internal.automaton.LookaroundProduct
import art.galushko.deregex.internal.automaton.MintermAlphabet
import art.galushko.deregex.internal.automaton.ReachableLengths
import art.galushko.deregex.internal.automaton.SubsetDeterminizer
import art.galushko.deregex.internal.automaton.SurroundingText
import art.galushko.deregex.internal.charset.CodePointRangeSet
import art.galushko.deregex.internal.limits.ByteBudget
import art.galushko.deregex.internal.normalizer.NormalizedPattern
import art.galushko.deregex.internal.normalizer.withItems
import art.galushko.deregex.internal.parser.RegexAst
import art.galushko.deregex.internal.parser.nodes

/** Runs the stages that turn a pattern into an automaton. */
internal object AutomatonCompiler {
    fun compile(pattern: String, options: RegexOptions): CompiledPattern {
        if (pattern.length > options.maxPatternLength) {
            throw RegexLimitExceededException.create(pattern, "patternLength", options.maxPatternLength.toLong())
        }
        val ctx = CompileContext(pattern, options)
        val language = selectAutomaton(ctx)
        val lengths = ReachableLengths.of(
            automaton = language.automaton,
            alphabet = language.alphabet,
            maxLength = language.matchLengths.last,
            byteBudget = ByteBudget(pattern, "reachabilityMemory", ctx.limits.maxReachabilityBytes),
            workBudget = ctx.workBudget,
        )
        return CompiledPattern(pattern, options, ctx.limits, language, lengths)
    }

    /** Deterministic automaton for everything that the pattern of [ctx] matches, not only for what is generated. */
    fun compileFullUnicodeDfa(ctx: CompileContext): Language {
        val (alphabet, nfa) = buildNfa(ctx, useSemantic = true) ?: run {
            val alphabet = MintermAlphabet.build(ctx, CodePointRangeSet.ALL_UNICODE_SCALARS, predicates = emptyList())
            return Language(alphabet, Automaton.EMPTY, 0..ctx.options.maxOutputLength, isAmbiguous = false)
        }
        return Language(alphabet, SubsetDeterminizer.determinize(ctx, nfa.automaton), nfa.matchLengths, isAmbiguous = false)
    }

    /**
     * Automaton to generate from. The syntax tree and the automata it was made from are only reachable from this call,
     * so they are gone before the arrays of the next stage are allocated.
     */
    private fun selectAutomaton(ctx: CompileContext): Language {
        val (alphabet, nfa) = buildNfa(ctx, useSemantic = false)
            ?: return Language(MintermAlphabet.EMPTY, Automaton.EMPTY, 0..ctx.options.maxOutputLength, isAmbiguous = false)
        if (AmbiguityChecker.check(ctx, nfa.automaton) == Ambiguity.UNAMBIGUOUS) {
            return Language(alphabet, nfa.automaton, nfa.matchLengths, isAmbiguous = false)
        }
        val dfa = SubsetDeterminizer.determinizeOrNull(ctx, nfa.automaton, nfa.matchLengths.last)
        return Language(alphabet, dfa ?: nfa.automaton, nfa.matchLengths, isAmbiguous = dfa == null)
    }

    /**
     * Automaton of the pattern with its lookarounds, or `null` if nothing matches. With [useSemantic] it reads all that
     * the pattern matches, otherwise only what may be generated.
     */
    private fun buildNfa(ctx: CompileContext, useSemantic: Boolean): Pair<MintermAlphabet, LengthBoundAutomaton>? =
        ctx.automatonBudget.scoped { buildNfaNextToTree(ctx, useSemantic) }

    /** Its caller releases the bytes of the syntax tree, which is not reachable any more after this call. */
    private fun buildNfaNextToTree(ctx: CompileContext, useSemantic: Boolean): Pair<MintermAlphabet, LengthBoundAutomaton>? {
        val prepared = PreparedPattern.of(ctx, useSemantic)
        val normalized = prepared.normalized
        if (normalized.isEmptyLanguage) {
            return null
        }
        val options = ctx.options
        val body = if (options.matchMode == MatchMode.FULL) dropOuterAnchors(normalized.body) else normalized.body
        val needs = AssertionNeeds.of(body, options.dialect)
        val universe = if (useSemantic) CodePointRangeSet.ALL_UNICODE_SCALARS else ctx.universe
        val domain = if (useSemantic) universe else collectDomain(ctx, body)
        val alphabet = MintermAlphabet.build(ctx, domain, collectPredicates(ctx, body, normalized, needs, useSemantic))
        return alphabet to LookaroundProduct(ctx, domain, alphabet).intersectAll(normalized.lookarounds) {
            if (needs.hasAssertions) {
                val hasMatchesInsidePairs = options.dialect == RegexDialect.ECMA_262 || !prepared.javaUsesSupplementarySearch
                val text = SurroundingText(universe, hasMatchesInsidePairs).takeIf { options.matchMode == MatchMode.SUBSTRING }
                AssertionCompiler(ctx, alphabet, needs, useSemantic).compile(body, text)
            } else {
                GlushkovCompiler(ctx, alphabet, useSemantic).compile(surroundWithText(ctx, body, universe, useSemantic))
            }
        }
    }

    /** Adds the text before and behind a match if the pattern only has to match a part of the string. */
    private fun surroundWithText(ctx: CompileContext, body: RegexAst, universe: CodePointRangeSet, useSemantic: Boolean): RegexAst {
        if (ctx.options.matchMode == MatchMode.FULL) {
            return body
        }
        val text = RegexAst.Repeat(RegexAst.CharAtom(universe, universe, startIndex = -1), 0, null)
        return RegexAst.Sequence(listOf(text, SubstringSimplifier(ctx, universe, useSemantic).simplify(body), text))
    }

    /** Drops the anchors at both ends of a pattern that has to match the whole string anyway. */
    private fun dropOuterAnchors(body: RegexAst): RegexAst = when (body) {
        is RegexAst.Assertion -> if (body.isInputStart || body.isInputEnd) RegexAst.Empty else body
        is RegexAst.Sequence -> body.withItems(
            body.items
                .dropWhile { item -> item is RegexAst.Assertion && item.isInputStart }
                .dropLastWhile { item -> item is RegexAst.Assertion && item.isInputEnd },
        )
        else -> body
    }

    /** All characters that may be generated. */
    private fun collectDomain(ctx: CompileContext, body: RegexAst): CodePointRangeSet {
        val text = if (ctx.options.matchMode == MatchMode.SUBSTRING) ctx.universe else CodePointRangeSet.EMPTY
        return atomsOutsideLookarounds(body)
            .map { atom -> atom.emission }
            .distinct()
            .fold(text) { domain, emission -> domain.union(emission, ctx.rangeBudget) }
    }

    /** The sets that the automaton has to tell apart. */
    private fun collectPredicates(
        ctx: CompileContext,
        body: RegexAst,
        normalized: NormalizedPattern,
        needs: AssertionNeeds,
        useSemantic: Boolean,
    ): List<CodePointRangeSet> = buildList {
        if (ctx.options.matchMode == MatchMode.SUBSTRING && !useSemantic) {
            add(ctx.universe)
        }
        atomsOutsideLookarounds(body).mapTo(this) { atom -> atom.codePoints(useSemantic) }
        for (lookaround in normalized.lookarounds) {
            atomsOutsideLookarounds(lookaround.body).mapTo(this) { atom -> atom.semantic }
            addAll(AssertionNeeds.of(lookaround.body, ctx.options.dialect).predicates)
        }
        // These include the sets of the lookarounds that are left in the body.
        addAll(needs.predicates)
    }

    private fun atomsOutsideLookarounds(root: RegexAst): Sequence<RegexAst.CharAtom> =
        root.nodes { node -> node !is RegexAst.Lookaround }.filterIsInstance<RegexAst.CharAtom>()
}
