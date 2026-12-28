# Contributing

## Report a bug

Open an [issue](https://github.com/GalushkoArt/deregex/issues/new/choose) with the pattern, the options, and the call. The
shorter the pattern, the faster the fix. Report vulnerabilities [in private](SECURITY.md).

Ask in an issue before you work on a large change, so that nobody does work that will not be merged.

## Build

You need JDK 21. Gradle comes with the repository.

| Command | What it does |
|---------|--------------|
| `./gradlew check` | Runs all tests and checks. CI runs the same |
| `./gradlew test --tests '*QuantifierTest'` | Runs one test class |
| `./gradlew test -PtestJavaVersion=25` | Runs the tests on another Java version, which has to be installed |
| `./gradlew apiDump` | Updates `api/deregex.api` after a deliberate change of the public API |
| `./gradlew dokkaGenerateHtml` | Writes the API documentation to `build/dokka/html` |
| `./gradlew docsFullBuild` | Builds the MkDocs site with Dokka API pages, merged sitemap, and Cloudflare layout in `build/docs/public/deregex` |
| `./gradlew docsServe` | Starts a local live preview of the documentation site |

To build or preview the documentation site locally (requires Python; override with `-PdocsPython=/path/to/python`):

```bash
./gradlew docsFullBuild   # Creates .gradle/docs-python venv and writes build/docs/public/deregex
./gradlew docsServe       # Live preview at http://127.0.0.1:8000/deregex/
```

`check` includes the tests, the style rules of [detekt](config/detekt.yml), the comparison of the public API with
`api/deregex.api`, unused dependencies, and a line coverage of at least 90 percent.

## Find your way around

Read [how it works](docs/how-it-works.md) first. It explains the stages, and lists the packages at the end.

These rules hold for all code:

- **The library has no dependencies** besides `kotlin-stdlib`.
- **The packages under `internal` form layers.** A package only uses the layers below it. `ArchitectureTest` checks it.
- **Nothing internal is public.** The module descriptor only exports `art.galushko.deregex`. Internal members of the public
  classes have `@JvmSynthetic`, so that Java callers do not see them.
- **The output is stable.** A change must not alter which string belongs to an index, or to a seed and an index. If it has
  to, that is a breaking change.
- **Every loop pays for its steps.** Code whose running time or memory depends on the pattern charges a `WorkBudget` or a
  `ByteBudget` before it does the work.

## Write tests

- Name a test class after the class or the behavior that it covers, and a test after what must hold. A reader should not
  need the history of a bug to understand its test.
- Test through the public API if you can. Tests of internal classes are for behavior that is hard to reach from there.
- Write the expected value by hand, or take it from another source. `JdkComparison` compares with `java.util.regex`,
  `NodeEcmaFixtures` holds results of Node.js, and `BruteForceOracle` tries all short strings.
- A bug fix comes with a test that fails without it, in the class of the behavior that was wrong.

## Open a pull request

- Keep it to one topic, and say why the change is needed.
- Add a line to the section `## Unreleased` of the [changelog](CHANGELOG.md) if users notice the change.
- `./gradlew check` has to pass.

By contributing you agree that your work is published under the [MIT license](LICENSE).
