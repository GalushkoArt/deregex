# Changelog

This project follows [semantic versioning](https://semver.org/). Until version 1.0, a minor version can contain breaking
changes. Which string belongs to an index, or to a seed and an index, counts as part of the API.

## 0.1.0 - 2026-12-29

First public release.

### Added

- `Deregex.compile` for patterns of `java.util.regex` and JavaScript, including lookarounds, word boundaries, and Unicode
  properties.
- `generate`, `generateAt`, and `values` for matching strings in shortlex order or at random from a seed.
- `generateNonMatching` for strings that do not match.
- `cardinality` for the number of matching strings.
- `withLength` for strings within a range of lengths.
- Limits on time and memory for every operation.
