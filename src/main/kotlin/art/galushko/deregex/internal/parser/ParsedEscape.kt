package art.galushko.deregex.internal.parser

/** What a backslash escape stands for. */
internal sealed class ParsedEscape {
    /** One character, such as `\n`, `\x41`, or `\*`. */
    class Literal(val codePoint: Int) : ParsedEscape()

    /** The literal text of `\Q...\E`. */
    class Quote(val codePoints: IntArray) : ParsedEscape()

    /** A character class, such as `\d` or `\p{L}`. */
    class CharSet(val sets: AtomSets) : ParsedEscape()

    /** A zero-width assertion, such as `\b`. */
    class Assertion(val kind: AssertionKind) : ParsedEscape()
}
