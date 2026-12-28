package art.galushko.deregex.internal.generation

import java.util.Random

/**
 * Draws strings at random. `docs/random-sampling.md` describes the algorithm step by step. It is part of the
 * contract, so neither the draws nor their order may change.
 */
internal class RandomSampler(private val context: GenerationContext, private val seed: Long) {
    /** Returns `null` if there is no string to draw from. */
    fun sampleAt(index: Long): String? {
        val shortest = context.compiled.lengths.firstIn(context.lengths) ?: return null
        val random = Random(mix(seed, index))
        val length = drawLength(shortest, random)
        if (length == 0) {
            return ""
        }
        val completions = context.completions(length, countsStrings = !context.compiled.language.isAmbiguous)
        if (completions.countsStrings) {
            val strings = PartialString(context, completions).completionCount()
            if (strings <= MAX_LONG) {
                val rank = random.numberBelow(strings.toLong()).toULong()
                return ShortlexUnranker(context).stringAt(rank, completions)
            }
        }
        return drawCharacters(completions, random)
    }

    private fun drawLength(shortest: Int, random: Random): Int {
        val longest = minOf(context.lengths.last.toLong(), shortest.toLong() + LENGTH_SPAN).toInt()
        val candidates = (shortest..longest).filter { length -> length in context.compiled.lengths }
        return if (candidates.size == 1) candidates[0] else candidates[random.nextInt(candidates.size)]
    }

    /** Draws one character after another, for sets that are too large or too costly to count. */
    private fun drawCharacters(completions: CompletionTable, random: Random): String {
        val text = PartialString(context, completions)
        while (text.remaining > 0) {
            val minterms = text.possibleMinterms()
            if (completions.countsStrings) {
                val steps = minterms.map(text::stepWith)
                val choice = drawCharacter(minterms, random) { i -> steps[i].completions }
                text.append(choice.codePoint, steps[choice.index])
            } else {
                val choice = drawCharacter(minterms, random) { 1UL }
                text.append(choice.codePoint, text.stepWith(minterms[choice.index]))
            }
        }
        return text.toString()
    }

    private fun drawCharacter(minterms: IntArray, random: Random, weightOf: (Int) -> ULong): WeightedCharacters.Choice {
        val characters = WeightedCharacters(context.alphabet, minterms, context.workBudget, weightOf)
        // Takes the high bits of the random number. The low bits of java.util.Random repeat after a few numbers.
        return characters.at(Math.unsignedMultiplyHigh(random.nextLong(), characters.places))
    }

    companion object {
        /** Lengths are drawn from the shortest one up to this many units more. */
        private const val LENGTH_SPAN: Int = 64
        private const val MAX_LONG: ULong = 0x7FFF_FFFF_FFFF_FFFFUL

        private const val GOLDEN_GAMMA: Long = -0x61C8_8646_80B5_83EB
        private const val FIRST_SHIFT: Int = 30
        private const val FIRST_MULTIPLIER: Long = -0x40A7_B892_E31B_1A47
        private const val SECOND_SHIFT: Int = 27
        private const val SECOND_MULTIPLIER: Long = -0x6B2F_B644_ECCE_EE15
        private const val LAST_SHIFT: Int = 31

        /** The SplitMix64 output function, which turns neighboring indexes into unrelated seeds. */
        private fun mix(seed: Long, index: Long): Long {
            val state = seed xor (index * GOLDEN_GAMMA)
            val mixedOnce = (state xor (state ushr FIRST_SHIFT)) * FIRST_MULTIPLIER
            val mixedTwice = (mixedOnce xor (mixedOnce ushr SECOND_SHIFT)) * SECOND_MULTIPLIER
            return mixedTwice xor (mixedTwice ushr LAST_SHIFT)
        }

        /** Every number below [bound] has the same chance. The JDK has such a method too, but may change its results. */
        private fun Random.numberBelow(bound: Long): Long {
            if (bound.countOneBits() == 1) {
                return nextLong() and (bound - 1L)
            }
            while (true) {
                val bits = nextLong() ushr 1
                val number = bits % bound
                // The largest values of `bits` do not reach all numbers below the bound, so they are drawn again.
                if (bits - number <= Long.MAX_VALUE - bound + 1L) {
                    return number
                }
            }
        }
    }
}
