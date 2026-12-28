package art.galushko.deregex

/** Tells why [Deregex.cardinality] could not count the strings. */
public enum class CardinalityUnknownReason {
    /**
     * Counting needs an automaton that reads every string in only one way. [Deregex.compile] could not build one, because it
     * would need more than [RegexOptions.maxStates] states, or more work or memory than allowed. This happens to patterns that
     * can match the same string in many ways.
     */
    STATE_LIMIT_EXCEEDED,

    /** Counting needs more work or memory than one operation may use. */
    WORK_LIMIT_EXCEEDED,
}
