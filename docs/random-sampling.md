---
description: Specification of deterministic seed-and-index random sampling in deregex using SplitMix64, length selection, and weighted transitions.
---

# Random sampling

This page specifies which string `SelectionMode.Random(seed)` returns for an index.

The result depends on the pattern, the options, the length bounds, the seed, and the index. You can ask for the indices in
any order and from any thread. The algorithm is part of the API. Another string for the same input is a breaking change in
the sense of semantic versioning, and the [changelog](../CHANGELOG.md) names it. There is one exception: a new version may be
able to count the strings of a pattern for which `cardinality()` returned `Unknown(STATE_LIMIT_EXCEEDED)` before. Step 2 then
gives other strings.

Java brings its own Unicode data. If the pattern uses them, for example with `\p{L}` or with Unicode case folding, a
Java version with newer data can give other strings.

## Random numbers

Each index has its own generator of random numbers. Its seed is a mix of the seed and the index, computed with the output
function of SplitMix64. All operations wrap at 64 bits, and `>>>` is the unsigned shift.

```
z = seed xor (index * 0x9E3779B97F4A7C15)
z = (z xor (z >>> 30)) * 0xBF58476D1CE4E5B9
z = (z xor (z >>> 27)) * 0x94D049BB133111EB
z = z xor (z >>> 31)
random = new java.util.Random(z)
```

The steps below use these numbers:

- `random.nextInt(bound)` and `random.nextLong()` are the methods of `java.util.Random`. Its documentation specifies them.
- `numberBelow(bound)` gives a number from 0 to `bound - 1`. All of them have the same weight:

  ```
  if bound is a power of two:
      return random.nextLong() and (bound - 1)
  repeat:
      bits = random.nextLong() >>> 1
      number = bits mod bound
  until bits - number <= 2^63 - bound
  return number
  ```

## Step 1: choose the length

The candidates are the lengths that a matching string can have, from the shortest length `m` up to `m + 64`. A length is a
number of UTF-16 code units. Longer strings are never chosen. Every candidate has the same chance:
`candidates[random.nextInt(candidates.size)]`. If there is only one candidate, no random number is used.

Without the bound of 64, almost all strings for `[a-z]*` would have thousands of characters. Use
`withLength(min, max)` to choose the lengths yourself.

## Step 2: choose the string

Let `n` be the number of strings with the chosen length. [Order of strings](order.md) defines the order of characters and
strings that this step uses.

**If `n` is at most 2^63 - 1**, the result is string number `numberBelow(n)`, counted from 0.

**If `n` is larger or unknown**, the string is chosen character by character. `n` is unknown if `cardinality()` returns
`Unknown(STATE_LIMIT_EXCEEDED)`. For every position:

1. The candidates are the characters that can come next, such that the string can still reach its length. They are in the
   order of characters.
2. The weight of a character is the number of ways to complete the string after it, but at most 2^64 - 1. If `n` is unknown,
   every weight is 1.
3. All weights are halved, rounding down, until their sum is at most 2^63 - 1. A weight never falls below 1.
4. Let `place` be the upper 64 bits of the product of `random.nextLong()`, read as an unsigned number, and the sum of the
   weights. The result is the first candidate for which the weights up to and including its own add up to more than `place`.

Step 4 chooses a character in proportion to its weight. It uses the upper bits because the lower bits of `java.util.Random`
repeat after a few numbers.

For a pattern such as `[ab]{64}`, whose branches are all equally large, every character has the same weight. In general, some
strings are more likely than others, for two reasons:

- Weights that reached 2^64 - 1 count as equal. For `a[0-9]{40}|b[0-9]{20}x{20}`, half of the strings start with `a`, although
  10^20 times as many strings start with `a` as with `b`.
- If `n` is unknown, the weights leave out the completions, so all characters that can come next have the same chance. Strings
  that share their start with few others are then more likely.

## What the strings are good for

The strings are test data. `java.util.Random` has 48 bits of state, so one length gives at most 2^48 different strings. Of
the 2^49 strings of `[ab]{49}`, at least half never appear. Whoever knows the pattern and the seed also knows the strings, so
do not use them as passwords or tokens.
