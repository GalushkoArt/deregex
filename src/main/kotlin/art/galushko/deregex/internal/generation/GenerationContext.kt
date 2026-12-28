package art.galushko.deregex.internal.generation

import art.galushko.deregex.internal.compiler.CompiledPattern
import art.galushko.deregex.internal.limits.ByteBudget
import art.galushko.deregex.internal.limits.WorkBudget

/** One call that generates strings of [compiled] with a length in [lengths], and the budgets of this call. */
internal class GenerationContext(
    val compiled: CompiledPattern,
    val lengths: IntRange,
) {
    val automaton = compiled.language.automaton
    val alphabet = compiled.language.alphabet
    val workBudget = WorkBudget(compiled.pattern, compiled.limits.maxWorkSteps)

    fun completions(targetLength: Int, countsStrings: Boolean): CompletionTable =
        CompletionTable(automaton, alphabet, compiled.lengths, targetLength, countsStrings, tableBudget(), workBudget)

    fun countingBudget(): ByteBudget = ByteBudget(compiled.pattern, "countingMemory", compiled.limits.maxCountingBytes)

    private fun tableBudget(): ByteBudget =
        ByteBudget(compiled.pattern, "reachabilityMemory", compiled.limits.maxReachabilityBytes)
}
