# Contributing

Thanks for helping keep Azure DevOps support alive in JetBrains IDEs!

**Quick links:**
[Report a bug](https://github.com/Bayrakovsky/azure-devops-intellij/issues/new?template=bug_report.md) ·
[Suggest a feature](https://github.com/Bayrakovsky/azure-devops-intellij/issues/new?template=feature_request.md)

## Requirements

- Any recent JDK to launch Gradle — the build itself provisions **JDK 21** automatically via the
  Gradle toolchain mechanism (foojay resolver).
- The Gradle wrapper (pinned to Gradle 9) — always use `./gradlew`.
- The build downloads binary dependencies (Microsoft ALM client jars, the TFS Java SDK) from GitHub
  releases and verifies them against SHA-256 hashes. A hash mismatch deletes the file and fails the
  build — just retry.
- For manual TFVC testing: a real Azure DevOps / TFS account and the
  [TEE CLC](https://github.com/microsoft/team-explorer-everywhere/releases) `tf` client.

## Building

```bash
./gradlew :plugin:buildPlugin   # plugin zip → plugin/build/distributions/
./gradlew :plugin:runIde        # sandbox IDE with the plugin (and reactive backend) installed
./gradlew verifyPlugin          # JetBrains Plugin Verifier against Rider 2026.1
```

## Project layout

| Module | What it is |
|---|---|
| `plugin` | The IntelliJ plugin (Java). Non-standard source layout: `src`, `test`, `resources`. |
| `client:protocol` | Shared rd protocol model (`TfsModel.kt`); `rdgen` generates bindings into backend/connector. Generated sources are build artifacts — never edit them by hand. |
| `client:backend` | Standalone Kotlin app hosting the TFS Java SDK in a separate JVM; shipped inside the plugin zip. |
| `client:backend:tfs-sdk` | Downloads and unpacks the Team Explorer Everywhere TFS SDK. |
| `client:connector` | Plugin-side rd connection library. |

TFVC operations run through one of two backends: the legacy `tf` CLI wrappers
(`plugin/external/commands/`) or the reactive client (`plugin/external/reactive/` → `client:*`
modules over the JetBrains rd protocol).

## Code style

Checkstyle **fails on violations**. It is not part of `buildPlugin`; run it with
`./gradlew :plugin:checkstyleMain` (CI does this on every push and pull request):

- Every Java source file must start with the MIT license header:
  ```
  // Copyright (c) Microsoft. All rights reserved.
  // Licensed under the MIT license. See License.txt in the project root.
  ```
  (Kept in the original Microsoft form — the code is MIT-licensed by Microsoft and this fork
  preserves the attribution.)
- 4-space indent, no tabs.
- No wildcard imports.

## Tests

The plugin has two test source sets, and the reactive TFVC backend has its own tests. CI runs all of
them on every push and pull request, and the release workflow runs them again before publishing:

```
./gradlew :plugin:unitTest       # plugin/test-unit: fast, IDE-independent tests (plain JUnit 4)
./gradlew :plugin:test           # plugin/test: platform tests (JUnit 4 + Mockito 5)
./gradlew :client:backend:test   # client/backend: tests of the reactive TFVC backend
```

Put tests for new logic that can be exercised without the IntelliJ platform into `plugin/test-unit`.
Tests that need platform classes go into `plugin/test`; those that need the IDE application or the
plugin's services extend `IdeaAbstractTest`, which boots a headless IntelliJ application.
Integration tests (`L2Tests`) additionally require a real Azure DevOps organization and
`MSVSTS_INTELLIJ_*` environment variables (see the upstream README history for the full list).

## Pull requests

Before opening a PR, please check:

- [ ] `./gradlew :plugin:buildPlugin :plugin:checkstyleMain` is green (the same command CI runs).
- [ ] `./gradlew :plugin:unitTest :plugin:test :client:backend:test` is green (add tests for new
      testable logic, see [Tests](#tests)).
- [ ] New Java files carry the license header.
- [ ] If the change is user-visible, it is described in `CHANGELOG.md` in the section of the upcoming
      version at the top (`## [X.Y.Z] — Unreleased`; add it if it does not exist yet) and in the
      matching `<change-notes>` entry in `plugin/resources/META-INF/plugin.xml`.
- [ ] For TFVC behavior changes: describe how you verified them against a real workspace
      (IDE + TEE CLC version).

## Release process (maintainer)

1. Set `buildNumber` in `gradle.properties` to the new version (the default for local builds; the
   release workflow overrides it from the tag).
2. Update `CHANGELOG.md`: the upcoming version section (`## [X.Y.Z] — Unreleased`) holds all changes
   of the release. Replace `Unreleased` with the release date (`## [X.Y.Z] — YYYY-MM-DD`) and point the
   link reference at the bottom to the new tag.
3. Add a `<li>X.Y.Z: …</li>` entry to `<change-notes>` in `plugin/resources/META-INF/plugin.xml`.
   This is the "What's New" text shown on JetBrains Marketplace and in the IDE plugin manager, so
   write it for users. The release workflow fails if the entry or the CHANGELOG section is missing.
4. Push a tag `vX.Y.Z` — the [release workflow](.github/workflows/release.yml) builds the plugin
   with that version, runs the Plugin Verifier, and publishes a GitHub Release with the zip and
   SHA-256 checksums.
5. The same workflow then signs the plugin and publishes it to
   [JetBrains Marketplace](https://plugins.jetbrains.com/) (`:plugin:publishPlugin`). This step
   requires the repository secrets `PUBLISH_TOKEN`, `CERTIFICATE_CHAIN`, `PRIVATE_KEY`, and
   `PRIVATE_KEY_PASSWORD`; if they are missing, it is skipped and only the GitHub Release is
   published. Marketplace updates go through JetBrains moderation before becoming visible.
