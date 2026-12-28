# Guide for coding agents

deregex generates strings that match a regular expression, and strings that do not. It is a library for Kotlin and Java.

Read [CONTRIBUTING.md](CONTRIBUTING.md) for the build commands, the rules for code, and the rules for tests. They apply to
you too. [docs/how-it-works.md](docs/how-it-works.md) explains the algorithms and the packages.

## Where things are

- `src/main/kotlin/art/galushko/deregex/`: public API
- `src/main/kotlin/art/galushko/deregex/internal/`: implementation, in layers
- `src/main/java/module-info.java`: exports the public package only
- `src/test/kotlin/art/galushko/deregex/`: tests of the public API by topic
- `src/test/kotlin/art/galushko/deregex/internal/`: tests of internal classes, in the package of the class
- `src/test/java/art/galushko/deregex/`: tests of the API as Java sees it
- `api/deregex.api`: the public API as text, written by `./gradlew apiDump`
- `mkdocs.yml`, `requirements.txt`, `wrangler.jsonc`: documentation site and Cloudflare Worker route config

## Before you finish

- Run `./gradlew check`. Use `./gradlew test --tests '*SomeTest'` while you work.
- Update the page in `docs/` that describes what you changed, and `CHANGELOG.md` if users notice it.
- Name test classes after a class or a behavior, never after a task, a phase, or an issue.
- Comments say why, or state a fact that the code cannot show. They do not tell the history of a change.
- The maximum line length is 160 columns.
