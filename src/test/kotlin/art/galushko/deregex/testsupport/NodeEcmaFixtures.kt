package art.galushko.deregex.testsupport

import art.galushko.deregex.MatchMode

/**
 * What Node.js 24.15.0 matches, recorded so that the tests need no Node.js.
 *
 * To record a result again, run `new RegExp(pattern, flags).test(value)` with every string over the alphabet for `search`,
 * and the same for ``(?:${pattern})(?![^])`` with the additional flag `y` for `full`.
 */
internal object NodeEcmaFixtures {
    val results: List<NodeResult> = listOf(
        // Anchors and line terminators.
        NodeResult("^.*$", "", "\n\r\u2028\u2029\u0085", 1, full = listOf("", "\u0085"), search = listOf("", "\u0085")),
        NodeResult("^$", "m", "a\n", 2, full = listOf(""), search = listOf("", "\n", "a\n", "\na", "\n\n")),
        NodeResult("\\n^", "m", "a\n", 2, full = listOf("\n"), search = listOf("\n", "a\n", "\na", "\n\n")),
        NodeResult("\\r^\\n", "m", "\r\n", 2, full = listOf("\r\n"), search = listOf("\r\n")),
        NodeResult("\\r$\\n", "m", "\r\n", 2, full = listOf("\r\n"), search = listOf("\r\n")),
        NodeResult("^a$", "m", "a\n", 2, full = listOf("a"), search = listOf("a", "a\n", "\na")),
        NodeResult("^a$", "", "a\n", 2, full = listOf("a"), search = listOf("a")),
        NodeResult("a$", "", "a\n", 2, full = listOf("a"), search = listOf("a", "aa", "\na")),
        NodeResult("$^", "m", "a\n", 2, full = listOf(""), search = listOf("", "\n", "a\n", "\na", "\n\n")),
        NodeResult("^a|b$", "m", "ab\n", 2, full = listOf("a", "b"), search = listOf("a", "b", "aa", "ab", "a\n", "bb", "b\n", "\na", "\nb")),
        NodeResult(".", "", "a\n\r", 1, full = listOf("a"), search = listOf("a")),
        NodeResult(".", "s", "a\n\r", 1, full = listOf("a", "\n", "\r"), search = listOf("a", "\n", "\r")),
        // Escapes and classes that mean something else in Java.
        NodeResult("\\v", "", "\u000B\n", 1, full = listOf("\u000B"), search = listOf("\u000B")),
        NodeResult("[\\b]", "", "\bb", 1, full = listOf("\b"), search = listOf("\b")),
        NodeResult("a\\h", "", "ah ", 2, full = listOf("ah"), search = listOf("ah")),
        NodeResult("a}", "", "a}", 2, full = listOf("a}"), search = listOf("a}")),
        NodeResult("a{b", "", "a{b", 3, full = listOf("a{b"), search = listOf("a{b")),
        NodeResult("[]", "", "a\n", 1, full = emptyList(), search = emptyList()),
        NodeResult("[^]", "", "a\n", 1, full = listOf("a", "\n"), search = listOf("a", "\n")),
        NodeResult("[a&&b]", "", "a&b", 1, full = listOf("a", "&", "b"), search = listOf("a", "&", "b")),
        NodeResult("[a[b]c]", "", "ab[]c", 3, full = listOf("ac]", "bc]", "[c]"), search = listOf("ac]", "bc]", "[c]")),
        NodeResult("\\Q", "", "Qa", 1, full = listOf("Q"), search = listOf("Q")),
        NodeResult("\\a", "", "a\u0007", 1, full = listOf("a"), search = listOf("a")),
        NodeResult("\\e", "", "e\u001B", 1, full = listOf("e"), search = listOf("e")),
        NodeResult("\\s", "", "a \u0085\u180E\uFEFF\u3000", 1, full = listOf(" ", "\uFEFF", "\u3000"), search = listOf(" ", "\uFEFF", "\u3000")),
        NodeResult("\\d", "u", "0\u0660", 1, full = listOf("0"), search = listOf("0")),
        // Letters that differ in case, with the Kelvin sign, the long s, and the capital sharp s.
        NodeResult("k", "iu", "kK\u212A", 1, full = listOf("k", "K", "\u212A"), search = listOf("k", "K", "\u212A")),
        NodeResult("\u00E9", "iu", "e\u00E9\u00C9", 1, full = listOf("\u00E9", "\u00C9"), search = listOf("\u00E9", "\u00C9")),
        NodeResult("\u00DF", "iu", "s\u00DF\u1E9E", 1, full = listOf("\u00DF", "\u1E9E"), search = listOf("\u00DF", "\u1E9E")),
        NodeResult("\\w", "iu", "k\u212As\u017F-", 1, full = listOf("k", "\u212A", "s", "\u017F"), search = listOf("k", "\u212A", "s", "\u017F")),
        NodeResult("\\W", "iu", "k\u212As\u017F-", 1, full = listOf("-"), search = listOf("-")),
        NodeResult("[^\\W]", "iu", "k\u212As\u017F-", 1, full = listOf("k", "\u212A", "s", "\u017F"), search = listOf("k", "\u212A", "s", "\u017F")),
        NodeResult("[\\W]", "iu", "k\u212As\u017F-", 1, full = listOf("-"), search = listOf("-")),
        NodeResult("\\b", "iu", "\u017F-", 2, full = emptyList(), search = listOf("\u017F", "\u017F\u017F", "\u017F-", "-\u017F")),
        NodeResult("\\b", "u", "\u017F-", 2, full = emptyList(), search = emptyList()),
        NodeResult("\\P{Lu}", "iu", "aA\u0130-", 1, full = listOf("a", "A", "-"), search = listOf("a", "A", "-")),
        NodeResult("\\p{Lu}", "iu", "aA-", 1, full = listOf("a", "A"), search = listOf("a", "A")),
        NodeResult("[^\\P{Lu}]", "iu", "aA-", 1, full = emptyList(), search = emptyList()),
        NodeResult("[^\\p{Lu}]", "iu", "aA-", 1, full = listOf("-"), search = listOf("-")),
        NodeResult("(?i:a)b", "u", "aAbB", 2, full = listOf("ab", "Ab"), search = listOf("ab", "Ab")),
        NodeResult("(?-i:a)b", "iu", "aAbB", 2, full = listOf("ab", "aB"), search = listOf("ab", "aB")),
        // Word boundaries, also next to a combining accent.
        NodeResult("a\\b\\u0301", "", "a\u0301", 2, full = listOf("a\u0301"), search = listOf("a\u0301")),
        NodeResult("a\\u0301\\b", "", "a\u0301", 2, full = emptyList(), search = emptyList()),
        NodeResult("\\b", "u", "a!", 2, full = emptyList(), search = listOf("a", "aa", "a!", "!a")),
        NodeResult("\\B", "u", "a!", 3, full = listOf(""), search = listOf("", "!", "aa", "a!", "!a", "!!", "aaa", "aa!", "a!!", "!aa", "!a!", "!!a", "!!!")),
        // Characters above U+FFFF, which take two units.
        NodeResult(
            "\\B", "u", "a\uD800\uDC00", 4,
            full = listOf(""),
            search = listOf(
                "", "aa", "\uD800\uDC00", "aaa", "a\uD800\uDC00", "\uD800\uDC00a", "aaaa", "aa\uD800\uDC00", "a\uD800\uDC00a", "\uD800\uDC00aa",
                "\uD800\uDC00\uD800\uDC00",
            ),
        ),
        NodeResult(
            "\\B", "u", "a\uD835\uDC00", 4,
            full = listOf(""),
            search = listOf(
                "", "aa", "\uD835\uDC00", "aaa", "a\uD835\uDC00", "\uD835\uDC00a", "aaaa", "aa\uD835\uDC00", "a\uD835\uDC00a", "\uD835\uDC00aa",
                "\uD835\uDC00\uD835\uDC00",
            ),
        ),
        NodeResult(
            "\\B", "u", "a\uD83D\uDE00", 4,
            full = listOf(""),
            search = listOf(
                "", "aa", "\uD83D\uDE00", "aaa", "a\uD83D\uDE00", "\uD83D\uDE00a", "aaaa", "aa\uD83D\uDE00", "a\uD83D\uDE00a", "\uD83D\uDE00aa",
                "\uD83D\uDE00\uD83D\uDE00",
            ),
        ),
        NodeResult(
            "\\B", "iu", "a\uD800\uDC00", 4,
            full = listOf(""),
            search = listOf(
                "", "aa", "\uD800\uDC00", "aaa", "a\uD800\uDC00", "\uD800\uDC00a", "aaaa", "aa\uD800\uDC00", "a\uD800\uDC00a", "\uD800\uDC00aa",
                "\uD800\uDC00\uD800\uDC00",
            ),
        ),
        NodeResult(
            "\\b", "u", "a\uD800\uDC00", 4,
            full = emptyList(),
            search = listOf("a", "aa", "aaa", "a\uD800\uDC00", "\uD800\uDC00a", "aaaa", "aa\uD800\uDC00", "a\uD800\uDC00a", "\uD800\uDC00aa"),
        ),
        NodeResult("\\b", "u", "!\uD800\uDC00", 4, full = emptyList(), search = emptyList()),
        NodeResult(
            "\\B|^....$", "u", "a\uD800\uDC00", 4,
            full = listOf("", "aaaa"),
            search = listOf(
                "", "aa", "\uD800\uDC00", "aaa", "a\uD800\uDC00", "\uD800\uDC00a", "aaaa", "aa\uD800\uDC00", "a\uD800\uDC00a", "\uD800\uDC00aa",
                "\uD800\uDC00\uD800\uDC00",
            ),
        ),
        NodeResult(
            "\\B|x[^a]", "u", "a\uD83D\uDE00", 4,
            full = listOf(""),
            search = listOf(
                "", "aa", "\uD83D\uDE00", "aaa", "a\uD83D\uDE00", "\uD83D\uDE00a", "aaaa", "aa\uD83D\uDE00", "a\uD83D\uDE00a", "\uD83D\uDE00aa",
                "\uD83D\uDE00\uD83D\uDE00",
            ),
        ),
        NodeResult(
            "(?<!.)(?!.)", "u", "a\uD800\uDC00", 4,
            full = listOf(""),
            search = listOf(
                "", "\uD800\uDC00", "a\uD800\uDC00", "\uD800\uDC00a", "aa\uD800\uDC00", "a\uD800\uDC00a", "\uD800\uDC00aa", "\uD800\uDC00\uD800\uDC00",
            ),
        ),
        NodeResult("(?<!.)(?!.)", "u", "a!", 3, full = listOf(""), search = listOf("")),
        NodeResult(
            "\\B.", "u", "a\uD800\uDC00", 4,
            full = listOf("\uD800\uDC00"),
            search = listOf("aa", "\uD800\uDC00", "aaa", "\uD800\uDC00a", "aaaa", "aa\uD800\uDC00", "\uD800\uDC00aa", "\uD800\uDC00\uD800\uDC00"),
        ),
        NodeResult(
            "^", "u", "\n\uD800\uDC00", 3,
            full = listOf(""),
            search = listOf("", "\n", "\n\n", "\uD800\uDC00", "\n\n\n", "\n\uD800\uDC00", "\uD800\uDC00\n"),
        ),
        NodeResult(
            "$", "u", "\n\uD800\uDC00", 3,
            full = listOf(""),
            search = listOf("", "\n", "\n\n", "\uD800\uDC00", "\n\n\n", "\n\uD800\uDC00", "\uD800\uDC00\n"),
        ),
        NodeResult(
            "^", "mu", "\n\uD800\uDC00", 3,
            full = listOf(""),
            search = listOf("", "\n", "\n\n", "\uD800\uDC00", "\n\n\n", "\n\uD800\uDC00", "\uD800\uDC00\n"),
        ),
        NodeResult(
            "$", "mu", "\n\uD800\uDC00", 3,
            full = listOf(""),
            search = listOf("", "\n", "\n\n", "\uD800\uDC00", "\n\n\n", "\n\uD800\uDC00", "\uD800\uDC00\n"),
        ),
        NodeResult("^.$", "u", "a\uD83D\uDE00", 3, full = listOf("a", "\uD83D\uDE00"), search = listOf("a", "\uD83D\uDE00")),
        NodeResult("[^a]", "u", "a\uD83D\uDE00", 3, full = listOf("\uD83D\uDE00"), search = listOf("\uD83D\uDE00", "a\uD83D\uDE00", "\uD83D\uDE00a")),
        // Repeated parts that can be empty.
        NodeResult(
            "(?:^|a){2}", "", "ab", 3,
            full = listOf("", "a", "aa"),
            search = listOf("", "a", "b", "aa", "ab", "ba", "bb", "aaa", "aab", "aba", "abb", "baa", "bab", "bba", "bbb"),
        ),
        NodeResult(
            "(?:^|a){2,3}", "", "ab", 3,
            full = listOf("", "a", "aa", "aaa"),
            search = listOf("", "a", "b", "aa", "ab", "ba", "bb", "aaa", "aab", "aba", "abb", "baa", "bab", "bba", "bbb"),
        ),
        NodeResult(
            "(?:^|a){2,}?", "", "ab", 3,
            full = listOf("", "a", "aa", "aaa"),
            search = listOf("", "a", "b", "aa", "ab", "ba", "bb", "aaa", "aab", "aba", "abb", "baa", "bab", "bba", "bbb"),
        ),
        NodeResult("(?:\\b|x){2}", "", "x-", 2, full = listOf("x", "xx"), search = listOf("x", "xx", "x-", "-x")),
        NodeResult(
            "(?:a?)*b", "", "ab", 3,
            full = listOf("b", "ab", "aab"),
            search = listOf("b", "ab", "ba", "bb", "aab", "aba", "abb", "baa", "bab", "bba", "bbb"),
        ),
        NodeResult(
            "(?:a|b?){2}", "", "ab", 3,
            full = listOf("", "a", "b", "aa", "ab", "ba", "bb"),
            search = listOf("", "a", "b", "aa", "ab", "ba", "bb", "aaa", "aab", "aba", "abb", "baa", "bab", "bba", "bbb"),
        ),
        // Lookarounds.
        NodeResult("a(?!b)", "", "ab", 2, full = listOf("a"), search = listOf("a", "aa", "ba")),
        NodeResult("a(?=b)", "", "ab", 2, full = emptyList(), search = listOf("ab")),
        NodeResult("(?<=a)b", "", "ab", 2, full = emptyList(), search = listOf("ab")),
        NodeResult("(?<!a)b", "", "ab", 2, full = listOf("b"), search = listOf("b", "ba", "bb")),
        NodeResult("^(?=ab)[ab]*$", "", "ab", 3, full = listOf("ab", "aba", "abb"), search = listOf("ab", "aba", "abb")),
        NodeResult(
            "^(?!ab)[ab]*$", "", "ab", 3,
            full = listOf("", "a", "b", "aa", "ba", "bb", "aaa", "aab", "baa", "bab", "bba", "bbb"),
            search = listOf("", "a", "b", "aa", "ba", "bb", "aaa", "aab", "baa", "bab", "bba", "bbb"),
        ),
        NodeResult("^[ab]*(?<=ab)$", "", "ab", 3, full = listOf("ab", "aab", "bab"), search = listOf("ab", "aab", "bab")),
        NodeResult("^(?=\\B)", "", "a!", 2, full = listOf(""), search = listOf("", "!", "!a", "!!")),
    )
}

/** The strings over [alphabet] of up to [maxLength] UTF-16 units that [pattern] matches with [flags], as a whole or anywhere. */
data class NodeResult(
    val pattern: String,
    val flags: String,
    val alphabet: String,
    val maxLength: Int,
    val full: List<String>,
    val search: List<String>,
) {
    /** The pattern with its flags in front. The library always works like the flag `u`. */
    val patternWithFlags: String = flags.replace("u", "").let { inline -> if (inline.isEmpty()) pattern else "(?$inline)$pattern" }

    fun matches(matchMode: MatchMode): List<String> = if (matchMode == MatchMode.FULL) full else search

    override fun toString(): String = "/${escaped(pattern).trim('"')}/$flags over ${escaped(alphabet)}"
}
