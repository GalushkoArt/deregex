package art.galushko.deregex.internal.compiler

import art.galushko.deregex.RegexOptions
import art.galushko.deregex.internal.automaton.Automaton
import art.galushko.deregex.internal.automaton.MintermAlphabet
import art.galushko.deregex.internal.automaton.ReachableLengths
import art.galushko.deregex.internal.limits.InternalLimits

/** Result of the compilation, from which strings are generated. It never changes, so threads can share it. */
internal class CompiledPattern(
    val pattern: String,
    val options: RegexOptions,
    val limits: InternalLimits,
    val language: Language,
    val lengths: ReachableLengths,
) {
    fun estimatedBytes(): Long =
        BASE_BYTES +
            pattern.length * BYTES_PER_CHAR +
            options.estimatedPayloadBytes() +
            language.alphabet.estimatedBytes() +
            language.automaton.estimatedBytes() +
            lengths.estimatedBytes()

    private companion object {
        const val BASE_BYTES: Long = 192L
        const val BYTES_PER_CHAR: Long = 2L
    }
}

/** The strings to generate: those that [automaton] accepts and whose length is in [matchLengths]. */
internal class Language(
    val alphabet: MintermAlphabet,
    val automaton: Automaton,
    /** Lengths that the lookarounds allow. The automaton itself does not know them. */
    val matchLengths: IntRange,
    /** Whether several paths of the automaton may read the same string, so that it is not enough to count paths. */
    val isAmbiguous: Boolean,
)
