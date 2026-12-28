package art.galushko.deregex.testsupport

/**
 * Patterns whose alternatives match the same strings. Their deterministic automaton has more than 2^20 states, so with any
 * `maxStates` the library walks sets of states instead, and it cannot count the values.
 */
internal object AmbiguousPatterns {
    const val HUGE: String = "(?:[ab]*a[ab]{20}|a[ab]*)"

    /** The same shape with an automaton of some hundred states, which fits the default `maxStates` but not a small one. */
    const val SMALL: String = "(?:[ab]*a[ab]{6}|a[ab]*)"
}
