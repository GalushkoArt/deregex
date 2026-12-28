package art.galushko.deregex.internal.automaton

import art.galushko.deregex.RegexOptions
import art.galushko.deregex.internal.compiler.AutomatonCompiler
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.util.concurrent.FutureTask

/** The compilers walk the syntax tree by recursion. The deepest tree that the parser accepts has to fit on a small stack. */
class DeepNestingTest {
    /** Every group adds a sequence, an alternation, and a repeat to the depth of the tree. */
    @ParameterizedTest
    @ValueSource(strings = ["", "\\b"])
    fun aPatternWithTheDeepestNestingCompilesOnASmallStack(assertion: String) {
        val depth = 128
        val pattern = assertion + "(?:a(?:b|c".repeat(depth / 2) + ")?d)?".repeat(depth / 2)

        val compiled = onSmallStack { AutomatonCompiler.compile(pattern, RegexOptions.DEFAULT) }

        assertThat(compiled.language.automaton.isEmpty).isFalse()
    }

    @Test
    fun aLongRepeatNeedsNoDeepStack() {
        val compiled = onSmallStack { AutomatonCompiler.compile("a{10000}", RegexOptions.DEFAULT) }

        assertThat(compiled.language.automaton.numStates).isEqualTo(10_001)
    }

    private fun <T> onSmallStack(action: () -> T): T {
        val task = FutureTask(action)
        Thread(null, task, "small-stack", STACK_BYTES).start()
        return task.get()
    }

    private companion object {
        const val STACK_BYTES: Long = 256L * 1024L
    }
}
