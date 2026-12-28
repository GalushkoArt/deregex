package art.galushko.deregex.internal.automaton

import art.galushko.deregex.internal.charset.BuiltInCharClasses

/**
 * What an assertion such as `$` allows behind the position where it holds. Each value allows less than the one before
 * it, so the greater of two values stands for both conditions together.
 */
internal enum class RestOfInput {
    ANYTHING,

    /** Nothing, or one line terminator of Java. The pair `\r\n` is one terminator. */
    FINAL_LINE_TERMINATOR,

    /** Nothing, or `\n`. */
    FINAL_LINE_FEED,
    NOTHING,
    ;

    /** What is still allowed behind [codePoint], or `null` if [codePoint] itself is not allowed. */
    fun after(codePoint: Int): RestOfInput? = when (this) {
        ANYTHING -> ANYTHING
        FINAL_LINE_TERMINATOR -> when {
            codePoint == '\r'.code -> FINAL_LINE_FEED
            BuiltInCharClasses.JAVA_LINE_TERMS.contains(codePoint) -> NOTHING
            else -> null
        }
        FINAL_LINE_FEED -> if (codePoint == '\n'.code) NOTHING else null
        NOTHING -> null
    }
}
