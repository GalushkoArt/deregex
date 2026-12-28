# Releasing

A release has two parts, because a version on Maven Central can never be changed or deleted. The first part uploads the
artifacts and drafts a GitHub release for the same commit. The second part publishes the draft, which creates the tag, after
you published the upload, and dispatches the documentation deploy from that tag.

## Once per repository

Make the repository **public** before creating environments (on the GitHub Free plan, environment protection rules only apply
to public repositories), and create both environments before running any release or docs workflow so GitHub does not
auto-create them unprotected.

1. Verify the namespace `art.galushko` in the [Central Portal](https://central.sonatype.com/) and create a user token.
2. Create a GPG key (or reuse an existing release signing key), and publish its public part to a key server
   (`keyserver.ubuntu.com` / `keys.openpgp.org`).
3. In the GitHub settings, create an environment `release` with yourself as a required reviewer and restrict deployment
   branches to `main`.
4. Add these secrets to the `release` environment: `MAVEN_CENTRAL_USERNAME`, `MAVEN_CENTRAL_PASSWORD`, `SIGNING_KEY` (the
   private key in ASCII armor), and `SIGNING_KEY_PASSWORD`.
5. In the GitHub security settings, enable private vulnerability reporting (which [SECURITY.md](SECURITY.md) links to),
   secret scanning, and push protection.
6. For coverage reports, add the repository to Codecov and add the secret `CODECOV_TOKEN` to the repository.
7. For the documentation site at `https://docs.galushko.art/deregex/`:
   - In the Cloudflare dashboard, verify that no Worker named `deregex-docs` exists and no Worker route already covers
     `docs.galushko.art/deregex*`. Do not detach the `docs.galushko.art` custom domain from the existing Cloudflare Pages
     project.
   - Create a dedicated API token from the **Edit Cloudflare Workers** template, scoped to your account and the `galushko.art`
     zone only (without Cloudflare Pages permissions).
   - In the GitHub settings, create an environment `docs` with yourself as a required reviewer, restrict deployment branches
     and tags to `main` and release tags, and add `CLOUDFLARE_ACCOUNT_ID` and `CLOUDFLARE_API_TOKEN`.

## For every release

1. In `CHANGELOG.md`, rename the section `## Unreleased` to `## <version> - YYYY-MM-DD`.
2. Set `version` in `gradle.properties` and in the installation snippets of `README.md`. Merge both changes to `main`.
3. Run the workflow **Release** on `main` with the version and the target `maven-central`. Do not merge workflow changes to
   `main` between this step and step 5.
4. Open the upload in the [Central Portal](https://central.sonatype.com/publishing/deployments), wait until its status is
   **VALIDATED**, inspect the files, and click **Publish**.
5. When the version is available on `repo1.maven.org`, run the workflow **Release** again on `main` with the target
   `github-release`. It compares the jar on Maven Central with the one in the draft, publishes the draft (creating the tag
   `<version>`), and dispatches the **Docs** workflow on that tag.
6. Approve the **Docs** deployment in the `docs` environment (or dispatch **Docs** manually on `<version>` / `main`). The
   site deploys as an isolated assets-only Worker on the route `docs.galushko.art/deregex*` and does not touch the
   Cloudflare Pages project or other Workers serving other paths on `docs.galushko.art`.

To repeat an upload before step 4, drop the deployment in the Central Portal and delete the draft of the GitHub release first.
If the workflow fails in step 3, look for both as well, because it may have failed after the upload.

To try the artifact before a release, run `./gradlew publishToMavenLocal` and use it from `mavenLocal()`.

To dry-run or preview the documentation Worker locally before publishing:

```bash
./gradlew docsFullBuild
npx --yes wrangler@4.177.0 deploy --dry-run
npx --yes wrangler@4.177.0 dev
```
