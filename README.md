# deregex

[![CI](https://github.com/GalushkoArt/deregex/actions/workflows/ci.yml/badge.svg)](https://github.com/GalushkoArt/deregex/actions/workflows/ci.yml)
[![Maven Central](https://img.shields.io/maven-central/v/art.galushko.deregex/deregex)](https://central.sonatype.com/artifact/art.galushko.deregex/deregex)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue)](LICENSE)

deregex generates strings that match a regular expression, and strings that do not. It is a library for Kotlin and Java,
and its only dependency is the Kotlin standard library.

**[Documentation](https://docs.galushko.art/deregex/)** |
**[Supported syntax](docs/syntax.md)** |
**[API reference](https://docs.galushko.art/deregex/api/)**

```kotlin
val code = Deregex.compile("[A-Z]{2}-[0-9]{4}")

code.generate()            // "AA-0000"
code.generateAt(1_234_567) // "ET-4567"
code.values().take(3)      // "AA-0000", "AA-0001", "AA-0002"
code.generateNonMatching() // "aaaaaaa"
code.cardinality()         // Exact(count=6760000)
```

Use it for test data, for examples in documentation, or to find out what a pattern really matches.

## What makes it different

- **It is exact.** The pattern is compiled to a finite automaton, so every returned string matches. If nothing matches,
  you get a clear answer instead of an endless search.
- **It understands lookarounds.** `(?=.*\d)(?=.*[a-z])[a-z\d]{8,}` works, and so do `^`, `$`, and `\b`.
- **It is deterministic.** The same pattern, options, and index always give the same string. For random strings, a seed is
  one of the options.
- **It has random access.** `generateAt(n)` computes the string number `n` without the ones before it.
- **It counts.** `cardinality()` tells how many strings match, up to 2^4096.
- **It is safe for unknown patterns.** Every operation is [limited](docs/limits.md) in time and memory.

It does not support backreferences, atomic groups, or possessive quantifiers. [Supported syntax](docs/syntax.md) has the
details.

## Install

deregex needs Java 21 or newer, and Kotlin 2.2 or newer if you use it from Kotlin.

```kotlin
dependencies {
    testImplementation("art.galushko.deregex:deregex:0.1.0")
}
```

```xml
<dependency>
    <groupId>art.galushko.deregex</groupId>
    <artifactId>deregex</artifactId>
    <version>0.1.0</version>
    <scope>test</scope>
</dependency>
```

The Java module is called `art.galushko.deregex`.

## Use

### Get strings

```kotlin
val word = Deregex.compile("(?:foo|ba[rz]){1,3}")

word.minLength                                  // 3
word.maxLength                                  // 9
word.withLength(min = 4).generate()             // "barbar"
word.values().filter { "foo" in it }.take(10)   // a lazy Sequence
word.cardinality().exactLongOrNull()            // 39
```

By default, strings come in *shortlex* order: shorter strings first, and strings with the same length in the order of their
characters. Every string appears once. [Order of strings](docs/order.md) has the details.

### Get random strings

```kotlin
val options = RegexOptions.build { selection(SelectionMode.Random(seed = 42)) }
val user = Deregex.compile("[a-z][a-z0-9_]{2,15}", options)

user.generateAt(0) // always the same string for this seed
user.generateAt(1) // another one
```

Because the string depends only on the seed and the index, a failed test can be repeated from these two numbers.
[Random sampling](docs/random-sampling.md) specifies the algorithm.

### Get strings that do not match

```kotlin
Deregex.compile("\\d+").generateNonMatching()       // "a"
Deregex.compile("[\\s\\S]*").generateNonMatchingOrNull() // null, because everything matches
```

### Choose the characters

`.` and `[^a]` match more than a million characters. deregex generates printable ASCII for them unless you say otherwise:

```kotlin
val options = RegexOptions.build {
    charUniverse(CharUniverse.LATIN_1_PRINTABLE) // or BMP, UNICODE, CharUniverse.ofChars("abcäöü")
}
Deregex.compile("[^a-z]+", options)
```

Characters that the pattern names, such as `é` or `[а-я]`, are always possible.

### Use JavaScript patterns

```kotlin
Deregex.compile("^\\p{Lu}\\w*$", RegexOptions.ECMA_262)
```

The JavaScript dialect looks for a match anywhere in the string, as `RegExp.prototype.test` does. The Java dialect
matches the whole string, as `Matcher.matches` does. Set `matchMode` to change that.

### Use it from Java

```java
RegexOptions options = RegexOptions.builder().maxOutputLength(100).build();
Deregex code = Deregex.compile("[A-Z]{3}", options);

String first = code.generate();
Iterator<String> all = code.values().iterator();
```

### Handle errors

All exceptions extend `RegexGenerationException`, which is an `IllegalArgumentException`:

| Exception | Meaning |
|-----------|---------|
| `RegexSyntaxException` | The pattern is not valid. It has the position and the reason |
| `UnsupportedRegexFeatureException` | The pattern is valid but uses a feature that deregex does not support |
| `RegexLimitExceededException` | The pattern needs too much time or memory. See [limits](docs/limits.md) |
| `UnsatisfiablePatternException` | There is no such string, for example for `a$b` |

`generateOrNull` and `generateNonMatchingOrNull` return `null` instead of the last one.

## Learn more

- [How it works](docs/how-it-works.md) follows a pattern from the text to the generated string.
- [Supported syntax](docs/syntax.md) lists both dialects and the differences from the original engines.
- [Limits](docs/limits.md) explains what stops an expensive pattern.
- [Order of strings](docs/order.md) specifies which string belongs to an index.
- [Random sampling](docs/random-sampling.md) specifies the random strings.
- [API reference](https://docs.galushko.art/deregex/api/) documents the public classes and methods.
- [Changelog](CHANGELOG.md)

## Contribute

Bug reports with a pattern are very welcome. [CONTRIBUTING.md](CONTRIBUTING.md) explains the build, the layers of the code,
and the tests.

## License

[MIT](LICENSE)
