---
description: Specification of shortlex string order and CharOrdering.READABLE vs CharOrdering.CODE_POINT character rankings in deregex.
---

# Order of strings

An index selects a string, so the order of the strings is part of the API. Another order is a breaking change in the sense
of semantic versioning.

Shorter strings come first. The length is the number of UTF-16 code units, as `String.length()` counts it, so a character
above `U+FFFF` counts twice. Strings with the same length are ordered by their first character, then by their second
character, and so on. `CharOrdering` decides which of two characters comes first.

`CharOrdering.CODE_POINT` orders characters by their code points.

`CharOrdering.READABLE` is the default. It goes through these ranges from top to bottom, and through the characters of each
range by their code points:

| First | Last | Characters |
|-------|------|------------|
| `U+0061` | `U+007A` | `a` to `z` |
| `U+0041` | `U+005A` | `A` to `Z` |
| `U+0030` | `U+0039` | `0` to `9` |
| `U+0021` | `U+002F` | ASCII punctuation from `!` to `/` |
| `U+003A` | `U+0040` | ASCII punctuation from `:` to `@` |
| `U+005B` | `U+0060` | ASCII punctuation from `[` to the grave accent |
| `U+007B` | `U+007E` | ASCII punctuation from `{` to `~` |
| `U+0020` | `U+0020` | Space |
| `U+00E0` | `U+00F6` | `à` to `ö` |
| `U+00F8` | `U+00FF` | `ø` to `ÿ` |
| `U+00DF` | `U+00DF` | `ß` |
| `U+00C0` | `U+00D6` | `À` to `Ö` |
| `U+00D8` | `U+00DE` | `Ø` to `Þ` |
| `U+00A1` | `U+00BF` | Latin-1 punctuation and symbols |
| `U+00D7` | `U+00D7` | `×` |
| `U+00F7` | `U+00F7` | `÷` |
| `U+0100` | `U+2027` | Characters above Latin-1 before the line separator |
| `U+202A` | `U+D7FF` | Characters behind the paragraph separator |
| `U+E000` | `U+FFFF` | Characters behind the surrogates, which deregex never generates |
| `U+10000` | `U+10FFFF` | Characters with two UTF-16 code units |
| `U+000A` | `U+000A` | Line feed |
| `U+000D` | `U+000D` | Carriage return |
| `U+0009` | `U+0009` | Tab |
| `U+000C` | `U+000C` | Form feed |
| `U+000B` | `U+000B` | Vertical tab |
| `U+00A0` | `U+00A0` | No-break space |
| `U+2028` | `U+2029` | Line separator and paragraph separator |
| `U+0085` | `U+0085` | Next line |
| `U+0000` | `U+0008` | Control characters |
| `U+000E` | `U+001F` | Control characters |
| `U+007F` | `U+0084` | Control characters |
| `U+0086` | `U+009F` | Control characters |
