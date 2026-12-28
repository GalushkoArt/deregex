# Security policy

## Supported versions

The latest release gets security fixes.

## Report a vulnerability

Please do not open a public issue. Use
[a private report](https://github.com/GalushkoArt/deregex/security/advisories/new) instead. The fix and the advisory are
published together, and the advisory names you unless you prefer otherwise.

## What counts as a vulnerability

deregex is meant to be safe for patterns from people you do not trust. Compiling a pattern or generating a string may fail
with a `RegexGenerationException`, but it must not:

- run without an end, or much longer than the [limits](docs/limits.md) suggest
- use so much memory that the JVM fails with `OutOfMemoryError`
- overflow the stack

A pattern that does one of these things with the default options is a vulnerability.
