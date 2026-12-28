package art.galushko.deregex.internal.parser

/**
 * Zero-width boundary assertion kinds produced by the parser.
 */
internal enum class AssertionKind {
    /** Line or input start anchor `^` (interpretation depends on `(?m)` and `(?d)`). */
    CARET,

    /** Line or input end anchor `$` (interpretation depends on `(?m)`, `(?d)`, and dialect). */
    DOLLAR,

    /** True beginning-of-input anchor `\A`. */
    INPUT_START,

    /** End-of-input or before final line terminator `\Z`. */
    INPUT_END_OR_FINAL_TERMINATOR,

    /** Strict end-of-input anchor `\z`. */
    INPUT_END,

    /** Word boundary `\b`. */
    WORD_BOUNDARY,

    /** Non-word boundary `\B`. */
    NON_WORD_BOUNDARY,
}
