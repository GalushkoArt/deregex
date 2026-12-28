package art.galushko.deregex.testsupport

import art.galushko.deregex.Deregex
import art.galushko.deregex.RegexOptions
import art.galushko.deregex.RegexOptionsBuilder

/** Compiles [pattern] in the Java dialect with the options that [configure] sets. */
internal fun compile(pattern: String, configure: RegexOptionsBuilder.() -> Unit = {}): Deregex =
    Deregex.compile(pattern, RegexOptions.build(configure))

/** Every second of [count] characters from [first] on. No two of them are neighbors, so each one is a range of its own. */
internal fun isolatedCharacters(count: Int, first: Int): String = buildString {
    for (i in 0 until count) appendCodePoint(first + 2 * i)
}

/** [count] characters in a row, starting with [first]. */
internal fun consecutiveCharacters(count: Int, first: Char): String = String(CharArray(count) { i -> first + i })
