---
description: How deregex compiles regex patterns to finite automata for deterministic generation, random access, counting, and non-matching strings.
---

# How deregex works

A regular expression describes a set of strings. The usual way to generate one of them is to walk the pattern and to
flip a coin at every `|` and `*`. That fails for patterns such as `(?=.*\d)[a-z0-9]{8}`, it repeats strings, and it
cannot tell how many strings there are.

deregex compiles the pattern to a finite automaton first. Questions about strings then become questions about paths in
a graph, and those have exact answers. This page follows one pattern through all stages:

```
(?:ab|a[bc])\d{1,2}
```

## Overview

```mermaid
flowchart LR
    P[pattern] --> T[syntax tree] --> N[normal form] --> A[automaton] --> D[automaton with<br>one path per string]
    N --> M[character groups] --> A
    D --> L[possible lengths]
    L --> G["generateAt, values"]
    L --> C[cardinality]
    D --> X[generateNonMatching]
```

`Deregex.compile` does everything up to the possible lengths. The other methods work on that result, which never changes.

## From the pattern to an automaton

### Parse

The [parser](../src/main/kotlin/art/galushko/deregex/internal/parser) reads the pattern in one of two dialects and builds
a syntax tree. Each atom, such as `a` or `\d`, becomes a set of code points. An atom has two sets:

- The set of characters that it **matches**. For `[^a]` these are more than a million.
- The set of characters that may be **generated** for it. For `[^a]` these are the characters of the configured
  `CharUniverse` without `a`.

Strings that match are generated from the second set. Lookarounds and `generateNonMatching` use the first set. A string
only counts as "not matching" if the pattern rejects it, whatever the universe is.

### Normalize

The [normalizer](../src/main/kotlin/art/galushko/deregex/internal/normalizer) rewrites the tree to a smaller one with the
same strings. For example, `a|b|c` becomes `[abc]`, and `(x?)*` becomes `x*`. It also moves lookarounds that apply to a
whole string, such as `(?=.*\d)` at the start, out of the tree. They come back in a later stage.

### Group the characters

An automaton with one edge per character would be huge for `\p{L}`. So deregex splits the characters into groups. Two
characters are in the same group if every atom of the pattern contains both of them or neither. The literature calls such a
group a *minterm*. The example has four groups:

| Group | Characters |
|-------|------------|
| 1 | `a` |
| 2 | `b` |
| 3 | `c` |
| 4 | `0` to `9` |

Every edge of the automaton is labeled with a group, and the size of the group counts when strings are counted.

### Build the automaton

[Glushkov's construction](https://en.wikipedia.org/wiki/Glushkov%27s_construction_algorithm) makes one state per atom and
one state for the start. An edge leads from atom `x` to atom `y` if `y` can follow `x` in a match.

```mermaid
stateDiagram-v2
    direction LR
    state "a" as a1
    state "b" as b1
    state "a " as a2
    state "[bc]" as bc
    state "\d" as d1
    state "\d " as d2
    [*] --> a1: a
    [*] --> a2: a
    a1 --> b1: b
    a2 --> bc: b, c
    b1 --> d1: 0-9
    bc --> d1: 0-9
    d1 --> d2: 0-9
    d1 --> [*]
    d2 --> [*]
```

Patterns with `^`, `$`, or `\b` in the middle need to know what surrounds each position. For them another construction
adds the necessary context to the states. States from which the end cannot be reached are removed.

### Apply the lookarounds

A lookahead at the start, such as `(?=.*\d)`, is a second condition on the whole string. The strings that satisfy both are
the strings that both automata accept. The product of two automata accepts exactly these strings. For a negative
lookahead, the second automaton is complemented first.

### Give every string one path

The example matches `ab0` in two ways, by `ab` and by `a[bc]`. Whoever counts paths counts this string twice. So deregex
checks whether the automaton is ambiguous. If it is, or if that takes too long to find out, the [subset
construction](https://en.wikipedia.org/wiki/Powerset_construction) turns it into a deterministic automaton. Each of its
states stands for the set of states that the original automaton could be in:

```mermaid
stateDiagram-v2
    direction LR
    state "C" as Cc
    [*] --> S
    S --> A: a
    A --> B: b
    A --> Cc: c
    B --> D: 0-9
    Cc --> D: 0-9
    D --> E: 0-9
    D --> [*]
    E --> [*]
```

Now each string has exactly one path. An automaton that is not ambiguous can skip this step, because the subset
construction can make an automaton exponentially larger. If the deterministic automaton would exceed a limit, such as
`maxStates`, deregex keeps the original one and works [without counts](#without-counts).

## From the automaton to strings

### Lengths

The last step of the compilation finds the lengths of all paths to an accepting state, up to `maxOutputLength`. In the
example these are 3 and 4. This gives `minLength` and `maxLength`, and it shows which lengths are worth a try.

### Index to string

`generateAt(123)` does not generate the 123 strings before it. It counts them.

There are 20 strings of length 3 (`ab` or `ac`, and one digit) and 200 strings of length 4. The index 123 is behind the
first 20, so the string has length 4 and is number 103 among those.

For length 4, a table says how many strings lead from each state to the end in the remaining characters. Row `r` of the
table follows from row `r - 1`, so it is filled backward from the end:

| Remaining characters | S | A | B | C | D | E |
|----------------------|--:|--:|--:|--:|--:|--:|
| 0 | | | | | 1 | 1 |
| 1 | | | 10 | 10 | 10 | |
| 2 | | 20 | 100 | 100 | | |
| 3 | 20 | 200 | | | | |
| 4 | 200 | | | | | |

Then the string is chosen character by character. Every step skips the characters whose completions all come before
number 103:

1. `a` is the only first character.
2. `b` has 100 completions, which are number 0 to 99. Number 103 comes after them, so the second character is `c`, and the
   string is number 3 among the completions of `ac`.
3. Each digit has 10 completions. Number 3 belongs to `0`.
4. The fourth digit in order is `3`.

`generateAt(123)` returns `ac03`.

### Iterate

`values()` walks the automaton depth first, one length after the other, and tries characters in the order of
[`CharOrdering`](order.md). The table tells it which characters still lead to the end, so it never runs into a dead end. The walk
follows sets of states, so two ways to match the same string are one path of the walk.

### Random strings

A random string with a given length is the string with a random number. [Random sampling](random-sampling.md) describes the
exact algorithm.

### Count

`cardinality()` counts the paths of all allowed lengths. The numbers have no upper bound in principle. deregex stops at
2^4096 and answers `ExceedsLimit`.

### Strings that do not match

`generateNonMatching()` builds a deterministic automaton for everything the pattern matches, over all of Unicode. A string
does not match if its path ends in a state that does not accept, or if there is no edge for one of its characters.
The search prefers lengths that a match could have, and takes the first such string in order. In the example it returns
`aaa`: there is no edge for the second `a`.

This automaton is built on the first call, because many callers never need it.

### Without counts

Some patterns are ambiguous, and their deterministic automaton is too large. A typical one is `.*a.{20}b.*`. A
deterministic automaton has to remember the places of the last 21 letters `a`, which takes two million states. For such a
pattern, the table only says whether there is a completion, not how many there are:

- `generate()` and `values()` work as always.
- `generateAt(n)` has to walk through the first `n` strings.
- `cardinality()` returns `Unknown(STATE_LIMIT_EXCEEDED)`.
- Random strings are possible, but not all strings of a length have the same chance.
- `generateNonMatching()` needs the deterministic automaton, so it throws `RegexLimitExceededException`.

## Limits

Regular expressions can describe huge automata in a few characters. Every stage above has a budget of steps and bytes and
stops with `RegexLimitExceededException` before it exceeds it. [Limits](limits.md) lists them.

## Where to find it

The packages under `art.galushko.deregex.internal` form layers. A package only uses the packages above it in this table.

| Package | Content |
|---------|---------|
| `limits` | Budgets for steps and memory |
| `collections` | Growing arrays and hash tables of `int` that charge a budget |
| `charset` | Sets of code points, Unicode properties, case folding, the order of characters |
| `parser` | Pattern to syntax tree, for both dialects |
| `normalizer` | Smaller tree with the same strings, checks of lookarounds |
| `automaton` | Character groups, construction, product, ambiguity, subset construction, lengths |
| `compiler` | Runs the stages in order |
| `generation` | Tables of completions, index to string, iteration, sampling, counting, complement |

The public classes are in `art.galushko.deregex`. `Deregex` is the entry point, and `AutomatonCompiler` shows all stages of
the compilation on one page.
