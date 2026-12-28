---
description: Supported Java and ECMA-262 JavaScript regex syntax in deregex, including lookarounds, unsupported features, and engine differences.
---

# Supported syntax

deregex reads two dialects. `RegexDialect.JAVA` follows `java.util.regex.Pattern` of JDK 21. `RegexDialect.ECMA_262` follows
JavaScript with the [flag `u`](#javascript-with-the-flag-u). A pattern that deregex accepts matches the same strings as in the
original engine. The [differences](#differences-from-the-original-engines) below are the exceptions.

A pattern with a feature that deregex does not support is rejected with `UnsupportedRegexFeatureException`. The exception
names the feature and its position. deregex never ignores a part of a pattern.

## Both dialects

| Syntax | Meaning |
|--------|---------|
| `abc`, `\.`, `\n`, `\t`, `\r`, `\f`, `\x41`, `\u0041`, `\cA` | Characters |
| `.` | Any character except line terminators. Every character under `(?s)` |
| `[abc]`, `[a-z]`, `[^a-z]` | Character classes |
| `\d`, `\D`, `\w`, `\W`, `\s`, `\S` | Predefined classes |
| `\p{L}`, `\P{L}`, `\p{Lu}`, `\p{Script=Greek}` | Unicode properties |
| `x*`, `x+`, `x?`, `x{2}`, `x{2,}`, `x{2,5}` | Repetition. A reluctant form such as `x*?` matches the same strings |
| <code>x&#124;y</code> | Alternation |
| `(x)`, `(?:x)`, `(?<name>x)` | Groups |
| `^`, `$`, `\A`, `\z`, `\Z` | Start and end of the input. `^` and `$` also match at lines under `(?m)` |
| `\b`, `\B` | Word boundaries |
| `(?i)`, `(?m)`, `(?s)`, `(?x)`, `(?i:x)`, `(?-i)` | Inline flags |
| `(?=x)`, `(?!x)`, `(?<=x)`, `(?<!x)` | [Lookarounds](#lookarounds) |

## Only in Java

| Syntax | Meaning |
|--------|---------|
| `\Q...\E` | Quoted text |
| `\a`, `\e`, `\x{1F600}`, `\012` | Characters |
| `\h`, `\H`, `\v`, `\V` | Horizontal and vertical whitespace |
| `[a-z&&[^aeiou]]`, `[a[b-d]]` | Intersection and union of classes |
| `\pL`, `\p{IsGreek}`, `\p{InGreek}`, `\p{Alpha}`, `\p{javaLowerCase}` | More names of properties |
| `(?u)`, `(?U)`, `(?d)` | Unicode case folding, Unicode versions of `\d`, `\w`, `\s`, and Unix line terminators |

## Only in JavaScript

| Syntax | Meaning |
|--------|---------|
| `\u{1F600}`, `\0` | Characters |
| `[]`, `[^]` | Class without any character, class with every character |
| `[\b]`, `\v` | Backspace, vertical tab |
| `\a`, `\Q`, `\h` and other escapes without a meaning | The escaped character itself |
| `a{`, `a{,3}` | A brace that does not start a quantifier stands for itself |

A pattern has no place for the flags that JavaScript writes behind it. Use inline flags instead. `(?i)` folds case like the
flags `iu`.

### JavaScript with the flag `u`

JavaScript reads a pattern differently if it has the flag `u`. deregex always reads it that way, so test the generated
strings with a `RegExp` that has the flag:

- A character is a whole code point. `^.$` matches one emoji, although it consists of two UTF-16 code units.
- Incomplete and old escapes such as `\x4`, `\u12`, `\c1`, and `\01` are syntax errors.
- A quantifier behind a lookaround, such as `(?=a)*`, is a syntax error.

deregex also accepts some patterns that are only valid without the flag. They mean the same as there: `\a` or `\-` is
the character behind the backslash, and `{`, `}`, `]`, and the hyphen in `[\d-z]` stand for themselves.

## Lookarounds

A lookaround that reads **exactly one character** can stand anywhere, for example `(?!a)`, `(?<=[0-9])`, or `(?=a|b)`.

A lookaround that reads **more than that** has to look at the whole input:

- A lookahead has to stand at the start of the pattern: `(?=.*\d)(?=.*[a-z]).{8,}`.
- A lookbehind has to stand at the end: `\w+(?<!admin)`.

With `MatchMode.SUBSTRING` the pattern can match in the middle of the input. A longer lookahead then needs `^` before
it, and a longer lookbehind needs an anchor for the end of the input behind it. In JavaScript that is `$`. In Java it is
`\z`, because `$` also matches before a line terminator at the end.

These forms are rejected: `x(?=ab)ab`, `(?<=ab)c`, and a lookaround inside of a lookaround.

A lookbehind in Java must have a greatest length, and must not match characters above `U+FFFF`.

## Not supported

| Feature | Example | Reason |
|---------|---------|--------|
| Backreferences | `(a)\1`, `\k<name>` | The matched strings are not a regular language |
| Atomic groups, possessive quantifiers | `(?>a)`, `a*+` | They depend on how an engine searches |
| Longer lookarounds in the middle | `x(?=ab)ab` | See [above](#lookarounds) |
| Grapheme clusters, line break matcher | `\X`, `\R`, `\b{g}` | |
| Position of the previous match | `\G` | A generated string has no previous match |
| Names of characters | `\N{BULLET}` | |
| Class operations of the JavaScript flag `v` | `[\p{L}--[a-z]]` | |
| Some repetitions that can match without reading a character, in Java | <code>(?:\b&#124;a)*</code> | Java leaves such a loop early, depending on the search |

## Differences from the original engines

- Two quantifiers in a row, such as `a{2}{3}`, and a quantifier with nothing before it, such as `{2}`, are syntax errors in
  both dialects. Java accepts them.
- `\A`, `\z`, and `\Z` are anchors in the JavaScript dialect too, and `\G` and `\X` are rejected. JavaScript itself reads
  all of them as letters, or rejects them if the pattern has the flag `u` or `v`.
- `\p{...}` and `\u{...}` always work in the JavaScript dialect. JavaScript itself needs the flag `u` or `v` for them.
- `(?x)`, and flags without a colon such as `(?i)`, work in the JavaScript dialect too. JavaScript itself only has the form
  `(?i:x)`, for `i`, `m`, and `s`.
- Unicode properties and case folding come from the running JVM. JDK 21 has Unicode 15.0.
- Generated strings and Unicode classes contain whole characters only, never a single surrogate.
- The option `customSpaceChars` gives `\s` and `\S` another meaning. The original engine may then reject a generated string.
  All other options keep the meaning of the pattern.
