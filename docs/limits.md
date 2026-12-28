---
description: Time and memory limits in deregex that keep compilation, generation, counting, and iteration bounded for untrusted patterns.
---

# Limits

A short pattern can need a huge automaton, and some patterns are written to do harm. Every operation of deregex therefore
counts its steps and the memory it needs. It stops with `RegexLimitExceededException` before it uses more than it may.

With the default options, one operation stops after 16.8 million steps. That takes a fraction of a second on a current
desktop processor. The automaton of a pattern takes at most 16 MiB while it is built.

## Options

| Option | Default | Allowed | What it limits |
|--------|--------:|--------:|----------------|
| `maxPatternLength` | 16,384 | 1 to 1,048,576 | Length of the pattern in UTF-16 code units |
| `maxOutputLength` | 10,000 | 0 to 1,000,000 | Length of generated strings in UTF-16 code units |
| `maxStates` | 16,384 | 1 to 1,000,000 | States of a deterministic automaton. Most of the limits below follow it |

If a pattern that you trust reaches a limit, raise `maxStates`. If the pattern has a large repetition such as `.{0,8000}`,
a smaller `maxOutputLength` can help too, because repetitions beyond it are cut off.

For patterns that you do not trust, the defaults are safe. Lower values make a rejection faster:

```kotlin
val strict = RegexOptions.build {
    maxPatternLength(500)
    maxOutputLength(200)
    maxStates(2_000)
}
```

## Names of the limits

`RegexLimitExceededException.limitName` has one of these names. The numbers are for the default options.

| Name | Default | Grows with | What reached the limit |
|------|--------:|------------|------------------------|
| `patternLength` | 16,384 | `maxPatternLength` | The pattern is too long |
| `astDepth` | 128 | | Groups and classes are nested too deeply |
| `astMemory` | 10 MiB | | Syntax tree |
| `rangeIntervals` | 32,768 | | Intervals in one set of characters |
| `rangeMemory` | 4 MiB | | All sets of characters |
| `minterms` | 2,048 | | Groups of characters that the pattern tells apart |
| `leftContexts` | 256 | | Different surroundings that `^`, `$`, and `\b` depend on |
| `nfaStates` | 32,768 | `maxStates`, `maxOutputLength` | States of the automaton, up to 131,072 |
| `nfaTransitions` | 524,288 | | Edges of the automaton |
| `nfaMemory` | 16 MiB | | Everything that is alive while the automaton is built |
| `productStates` | 16,384 | `maxStates` | Combination of the pattern with a lookaround |
| `states` | 16,384 | `maxStates` | Deterministic automaton for `generateNonMatching` or a negative lookaround |
| `dfaTransitions` | 262,144 | `maxStates` | Edges of that automaton, up to 524,288 |
| `subsetStorage` | 4 MiB | | Sets of states during the subset construction |
| `reachabilityMemory` | 4 MiB | | Table of possible lengths, or table of possible completions |
| `countingMemory` | 8 MiB | | Counts by length for `generateAt` and `cardinality` |
| `walkMemory` | 16 MiB | | One iterator of `values()` |
| `workSteps` | 16,777,216 | `maxStates` | Steps of one operation, from 1,000,000 to 64,000,000 |

New versions can add names and change the fixed numbers. Do not rely on the exact point at which a pattern is rejected.

## What counts as one operation

- `compile` has one budget for all of its stages.
- `generateAt`, `cardinality`, and `generateNonMatching` have a new budget for every call.
- `values()` has a new budget for every string. An iterator that reached a limit stays at that limit.

`cardinality` does not throw. It answers `Cardinality.Unknown` with the reason `WORK_LIMIT_EXCEEDED`.

## Order of the errors

A pattern can have several problems at once. `compile` reports the first one in this order:

1. A syntax error or a limit of the parser, whichever comes first in the pattern
2. The leftmost feature that the parser does not support, such as a backreference
3. The leftmost lookaround or repetition that is not supported in its place
4. A limit of a later stage
