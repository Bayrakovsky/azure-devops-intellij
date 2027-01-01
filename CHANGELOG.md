# Changelog

All notable changes to the Azure DevOps plugin fork are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/).

## [2.0.12] — 2027-01-01

An urgent fix for 2.0.11: the list of team projects did not load after signing in.

### Fixed

- Checking out a TFVC repository and importing a project into Git work again, on Team Foundation Server
  and on Azure DevOps Services. In 2.0.11 the sign-in succeeded, but the list of team projects stayed
  empty with "Unexpected errors were encountered while querying the server". Your server, connection
  and credentials were not the cause. Cloning a Git repository and projects that were already set up
  were not affected.
- The team project of a TFVC workspace is found in the project list again if the server does not find
  it directly by its name.

## [2.0.11] — 2026-12-28

A large bug-fix release after a review of all actions of the plugin, on an emulated server and on a real
Team Foundation Server. The IDE can now also send the plugin's errors to the maintainer, and a one-time
window thanks you for using the plugin.

### Added

- Errors and UI freezes caused by the plugin can now be reported to the maintainer from the IDE:
  the IDE Internal Errors dialog offers "Report to the Third-Party Plugin", and the report (stack
  trace, thread dumps for freezes, IDE/OS/plugin versions, optional comment) goes to the plugin's
  JetBrains Marketplace page. Nothing is sent without the user's consent unless automatic error
  reporting is enabled in the IDE. The plugin uses JetBrains' standard Marketplace error handler;
  `SECURITY.md` and `README.md` describe what a report contains.
- After the first operation the plugin completes successfully (check-in, update, pull request,
  checkout or import), a small window says thank you and links to the GitHub repository, in case you
  would like to star it, and to its Discussions. It appears once: "Don't show again" is selected from
  the start. The window neither blocks the IDE nor takes the keyboard focus, and the plugin sends
  nothing: your browser opens only if you click a link. The same link is available at any time as
  "Star on GitHub" in the Feedback menu.
- The license agreements of the `tf` command-line client and of the TFS SDK are offered when they are
  needed for the first time. Before, TFVC simply did not work until you found out about `tf eula`.
- Creating a TFVC branch, and loading the items and branches for the TFVC actions, can be canceled.

### Fixed

Sign-in and connections:

- TFVC no longer waits forever, until the IDE is restarted, if the server could not be reached at first
  (VPN turned off, proxy, untrusted certificate). If the process of the reactive TFVC client or of `tf`
  has stopped, the next operation starts it again.
- Requests to a server that does not answer end with an error after a time limit, and several answers with
  errors in a row, for example after a password change, no longer block all further requests.
- Signing in with NTLM no longer fails at random when several requests are sent at the same time.
- The sign-in window no longer appears twice, a rejected password is not sent again and again (which could
  lock the account), and canceling the sign-in is not an error. The IDE no longer waits forever if the
  sign-in in the browser fails.
- Two open projects of the same collection no longer push each other's connection out, which repeated the
  sign-in requests before every operation. A workspace mapped at `$/` gets its credentials.
- The "No proxy for" list of the IDE is respected.
- The TFVC checkout window and the Git import window list all team projects instead of the first 100.

TFVC files and status:

- Workspaces with a cloaked folder are recognized by the reactive client, and mappings of one level
  (`$/folder/*`) are supported.
- Files and folders with ".tf" in their path (`.tfignore`, `*.tf`, `Company.Tfs`) are no longer invisible
  to TFVC.
- Renaming, moving and deleting work for folders that are not empty or contain changed, new or ignored
  files, for ignored files, and for files that are not checked in yet.
- Files deleted outside the IDE are shown as missing, and can be restored or scheduled for deletion.
- If the status cannot be loaded, the changes stay in the list and the reason is shown.
- "Checkout", renaming and moving keep the lock of a file (reactive client). After "Checkout" the file is
  writable in the editor at once.
- The list of changes appears faster if there are renamed files (`tf` client): `tf` is no longer started
  twice for each of them.
- "Add to .tfignore" explains why a file cannot be added instead of failing with an internal error.
- Changed files inside a renamed folder, changes of the encoding, and files of a branch are shown and
  compared correctly. Files with a byte order mark no longer differ in the first line.
- On Windows, paths with non-Latin characters are read correctly from the output of `tf`. On macOS and
  Linux, `tf` is found on the `PATH`, and relative paths in its output are resolved correctly.

TFVC check-in, update, history, branches and merges:

- Check-in: a comment keeps its lines and may start with "@"; a changeset that was created is not reported
  as failed; the reason of a refusal is shown, without the usage text of `tf`.
- Update: conflicts are shown again until they are resolved, also conflicts of an earlier merge, of deleted
  files, and of local files that are in the way of new files from the server. Merged files are listed, and
  no message is lost.
- The conflict window is no longer empty after a merge or if the details of one conflict are unknown.
  "Merge" uses the right source of the merge, handles branches without a common version, saves the merged
  text to the file at once, and does not try to merge binary files.
- After a merge with open conflicts the plugin no longer says that everything was merged. The change of a
  file that was renamed in both branches is checked in with the others.
- Merge no longer replaces the branch you have selected with another one, and it asks for a branch if none
  is selected. Branch reports a refusal of the server instead of success.
- Lock and Unlock work again. A failed lock is no longer reported as successful, and the current lock of an
  item is read correctly from the output of `tf`.
- Checkout and Edit Workspace name the files that could not be downloaded, and the workspace windows show
  why a workspace could not be loaded.
- History, diff and the Repository tab: old versions are shown with their exact content and encoding, the
  date filter works, and the last changeset of the list shows its changes correctly. Comparing a file that
  is not on the server, for example after a local rename, no longer causes an error of the IDE.
- Large answers of the server no longer fail when `tf` runs on Java 24 or later.

Git, pull requests, work items and builds:

- SSH addresses of Azure DevOps (`git@ssh.dev.azure.com:v3/...`) are recognized, and a project may have SSH
  and HTTPS remotes.
- A pull request is created in the repository of the selected remote, and `main` is offered as the target.
  The filter of the Pull Requests tab no longer fails if the server has not checked the merge yet.
- Work items: "tree" and "direct links" queries work, and folders are no longer offered as queries.
- The build status follows the current Git branch and uses the default branch of the repository, not always
  `master`.
- Pull requests, work items and builds no longer get stuck if several of them are loaded at the same time.
- Creating a branch for a work item shows why the server has refused it.
- "Open in browser" works for files and branches with spaces and other special characters in the name.
- The `vsts checkout` command works while the IDE is running. If the branch of a checkout link does not exist
  anymore, the default branch is checked out, and a message tells about it.

Windows and settings:

- The IDE no longer freezes while the plugin talks to the server in the Merge, Manage Workspaces, Edit
  Workspace and settings windows, in the toolbar and in the status bar.
- Settings: "Reset" and "Test" on the TFVC page work as expected, and updating or deleting a saved password
  acts on the selected one after the table was sorted.
- Errors show their reason instead of "Unknown error", an internal key or a stack trace. Expected problems,
  such as a refused check-in, are no longer reported as errors of the IDE.
- Visual Studio 2022 and 2026 are found when the plugin looks for its `tf.exe`.

### Changed

- `httpclient` is updated to 4.5.14.
- About 300 new automated tests. The tests of the reactive backend now also run in CI and before each
  release.

## [2.0.10] — 2026-10-29

Bug-fix release for TFVC: adding or deleting files in projects mapped to `<Project>` no longer
reports a false IDE error.

### Fixed

- Adding or deleting files in a TFVC project whose VCS mapping is the project-default `<Project>`
  entry (Settings → Version Control → Directory Mappings), for example saving or removing a run
  configuration stored as a project file, no longer reports an IDE error
  "Invalid empty file path: ''". The check for names TFVC cannot store (a `$` at the start of any
  path component) read the empty directory of that mapping verbatim; it now uses the VCS roots the
  IDE resolves for the mapping. As a side effect the check no longer looks at folders above the
  project root for such projects.

### Changed

- Added tests for the TFVC invalid-path check (`TFVCUtilTest`).
- `CONTRIBUTING.md` now matches the current setup: the platform test suite (`:plugin:test`) runs
  locally and in CI, and Checkstyle runs as `:plugin:checkstyleMain` rather than as part of
  `buildPlugin`. `SECURITY.md` no longer claims the plugin is unsigned: releases are signed and
  published to JetBrains Marketplace by the release workflow.

## [2.0.9] — 2026-09-17

Bug-fix release for TFVC: VCS root detection in projects with very deep directories, and the Work
Items tab in collections with more than 100 team projects.

### Fixed

- Opening a project with very deep directories (for example a Chrome for Testing bundle under
  `bin/Debug`) no longer floods the IDE with one "TF205022: The following path contains more than the
  allowed 259 characters" error per directory. The TFS SDK rejects local paths longer than 259
  characters on every OS, so such directories are now treated as not under TFVC. Any other failure of
  the TFVC client during VCS root detection is logged as a warning instead of being reported as a
  plugin error.
- The Work Items tab of a TFVC project no longer fails with "Cannot invoke
  TeamProjectReference.getId() … getTeamProjectReference() is null" when the collection has more than
  100 team projects. The plugin looked up the team project only in the first page of the project list
  the server returns by default, so a project beyond it was never found and both the work item list
  and the query drop-down stayed empty. It now asks the server for the project by name and falls back
  to going through every page of the list. The same missing project also broke "Compare with Latest
  Repository Version" for such TFVC projects. If the project still cannot be found, the Work Items tab
  reports which team project is missing instead of a NullPointerException.

### Changed

- The release workflow now checks the release notes before building: it fails if `CHANGELOG.md` has
  no section for the tagged version or `plugin.xml` has no `<change-notes>` entry for it.
  `CONTRIBUTING.md` describes the full release checklist (version in `gradle.properties`, CHANGELOG
  section, Marketplace "What's New" entry, tag).

## [2.0.8] — 2026-09-11

Maintenance release, no user-facing changes: the plugin behaves exactly as in 2.0.7. This release
restores the automated test safety net and clears the remaining compiler warnings.

### Changed

- Finished the PowerMock → Mockito 5 migration and restored the full legacy platform test suite
  (960 tests, `./gradlew :plugin:test`), which is now wired into CI to run on every push/PR and before
  each release alongside `:plugin:unitTest`. The `test` task loads Mockito's inline mock maker as a
  `-javaagent` so mocking works on the JetBrains Runtime (Java 25).
- Resolved every `[unchecked]` compiler warning across the plugin sources through generics
  parameterization and scoped `@SuppressWarnings`, with no change in runtime behavior.

## [2.0.7] — 2026-08-11

Maintenance release, no new features. Completes the bulk of the deprecated API cleanup started in
2.0.5: the Plugin Verifier warning count against the 2026.2 platform drops from 4 scheduled-for-removal
plus 47 deprecated usages to 2 plus 1, and the remaining three are overrides of platform methods that
must stay while the plugin still supports 2026.1.

### Changed

- The Git and TFVC checkout providers now plug into the "Get from Version Control" dialog through the
  current `VcsCloneComponent` API instead of the `doCheckout` method scheduled for removal. The
  familiar Azure DevOps login/repository selection UI is embedded into the dialog and behaves as
  before.
- Replaced the deprecated `java.util.Observable`/`Observer` (deprecated since Java 9) across all UI
  models and controllers with the plugin's own drop-in implementation with identical semantics,
  covered by new unit tests.
- Replaced the remaining batch of deprecated platform and JDK APIs one-to-one: commit selection in the
  VCS log toolbar action, right-click detection in the Pull Requests and Work Items tabs, the string
  bundle lookup, the changes refresh after editing `.tfignore`, TFVC root detection (`VcsRootChecker`
  now asked through `VirtualFile`), the download link in the TFVC settings page, showing the conflict
  resolution dialog, `FilePath` construction, the checkbox label in the Create Branch form, the pull
  request diff browser (now the async variant), the push error type, and URL validation (now built on
  `java.net.URI`, which additionally rejects malformed URLs with raw spaces or non-punycode hosts).
- Prepared `TFSFileSystemListener` for the 2026.2 file operations API: the new `copyFile` method is
  implemented alongside the legacy `copy`/`afterDone` pair that platform 2026.1 still requires.

### Added

- A new `test-unit` source set with plain JVM unit tests (`./gradlew :plugin:unitTest`) that compiles
  and runs independently of the legacy PowerMock-based test suite; it covers the new
  `Observable`/`Observer` implementation and URL validation.

### Fixed

- The TFVC "Create Branch" dialog now validates the target: it must be a server path starting with `$/`
  (for example `$/TeamProject/NewBranch`). Previously a bare name like `qw12` was passed straight to the
  `tf` client, which failed in the background with a cryptic "First free argument must be a server path"
  error; the dialog now keeps the Create button disabled and shows a clear hint until a valid path is
  entered.
- The context menu in the Pull Requests and Work Items tabs is now rendered through the platform popup
  factory instead of a raw Swing popup menu, which on the current platform showed the items collapsed on
  top of each other, without hover highlight and effectively unclickable. The menu contents and actions
  are unchanged.
- Right-clicking a row in the Pull Requests or Work Items tab now selects that row (it also highlights),
  so the context-menu action runs against the item under the cursor. Previously the selection was left
  unchanged, and in particular "Create Branch" in the Work Items tab could throw an
  `IndexOutOfBoundsException` when nothing was selected; that action is now also guarded against an empty
  selection.
- TFVC checkout no longer leaves an orphaned server workspace behind. A TFVC workspace is named after
  the target folder and is registered on the server, so a second checkout into a folder of the same name
  used to fail because the workspace from a cancelled attempt still existed. Cancelling the "Edit the
  workspace before getting sources" dialog now deletes the workspace that was just created.
- TFVC checkout no longer fails silently when it cannot create the workspace. The "workspace already
  exists" error is now detected reliably (it is matched on the stable part of the tf message rather than
  an exact template) and reported with a clear dialog that names the workspace. The dialog offers a "Fix
  Workspace on Server" button that deletes the conflicting workspace and retries the checkout in place;
  the default OK button leaves it untouched (it can still be removed later from Manage Workspaces). Any
  other workspace-creation failure is now surfaced as an error dialog too, instead of the progress bar
  just disappearing with no feedback.

## [2.0.6] — 2026-08-09

Maintenance release, no new features. Continues the gradual, low-risk replacement of deprecated
platform API calls started in 2.0.5. All replacements are one-to-one with no intended behavior
change. The remaining deprecated and scheduled-for-removal warnings are larger migrations and will
be addressed in later, dedicated releases.

### Changed

- Replaced deprecated platform APIs: the single-argument `IconLoader.getIcon(String)` (now passes an
  explicit anchor class), the no-argument `UIUtil` tree selection color getters (now the current
  boolean overloads), the deprecated `com.intellij.reference.SoftReference` constructor in the string
  bundle cache (now `java.lang.ref.SoftReference`), and the build status bar widget's
  `getPresentation(PlatformType)` override (now the no-argument `getPresentation()`, which also drops
  the deprecated `PlatformType` enum).

### Fixed

- The "Manage Workspaces" dialog no longer shows a non-working help ("?") button. It was a leftover
  from the original Microsoft plugin with no help content wired up, so clicking it only logged a "null
  topic" error. The button has been removed.

## [2.0.5] — 2026-08-03

Maintenance release, no new features. Replaces a first small batch of deprecated platform API
calls with their current equivalents. All replacements are one-to-one with no intended behavior
change; the rest of the deprecated and scheduled-for-removal warnings will be addressed in later
releases.

### Changed

- Replaced deprecated platform APIs: the internal container `HashMap` (now `java.util.HashMap`),
  `ModalityState.NON_MODAL` (now `ModalityState.nonModal()`), the `EmptyIcon` constructor (now
  `EmptyIcon.create()`), stream reading via `StreamUtil` (now `InputStream.readAllBytes()`), and the
  `ActionPlaces.isPopupPlace` place check (now `AnActionEvent.isFromContextMenu()`).
- Reworked the Feedback button. It no longer opens the old Microsoft "Send a Smile / Send a Frown"
  dialog, whose comment was never actually sent anywhere. It is now a small menu that links to the
  community fork's own channels: the plugin's review page on JetBrains Marketplace, GitHub Issues, and
  GitHub Discussions.

### Fixed

- Background UI updates were deferred until the current modal dialog closed, so several dialogs hung on
  a spinner. This was a regression from 2.0.2, where the internal `getAnyModalityState()` call was
  replaced with `defaultModalityState()`; on a background thread the latter resolves to a non-modal
  state and postpones the update. Restored the original behavior through the public `ModalityState.any()`.
  This fixes cloning a TFVC repository (the repository project list hung on "loading projects") and the
  Edit Workspace dialog (every field stuck on "Loading...").
- Adding a working folder before the workspace finished loading no longer throws
  `ArrayIndexOutOfBoundsException`. The mappings table now creates its columns up front instead of only
  after the workspace data arrives.
- Cloning a Git repository ("Clone Repository" → "Azure DevOps Git") no longer fails immediately with an
  "Access from Event Dispatch Thread (EDT) is not allowed" error. The Git executable version check now
  runs on a background thread under a modal progress, as the current platform requires.

## [2.0.4] — 2026-07-24

Maintenance release, no new features. Follows up on 2.0.3: removes the last internal API
usage, replaces a batch of deprecated platform API calls, and drops one more API that is
scheduled for removal. This keeps the plugin working as these APIs are deleted in later IDE
versions.

### Changed

- The reactive TFVC client now finds its bundled backend through the public `PathManager` API
  instead of the internal `PluginManager.getPlugin(PluginId)` API. This removes the last
  Internal API warning, so the plugin verifier reports no internal API usages.
- Replaced deprecated platform APIs across the plugin: application and project service lookups
  (`ServiceManager`), null checks (`ObjectUtils`), project base directory lookups, saving open
  documents before a checkout, and background task progress options. No intended behavior changes.
- The credentials prompt now uses its own user name / password dialog instead of the platform's
  `vcsUtil.AuthDialog`, which is scheduled for removal.

### Fixed

- The credentials prompt now opens on top of the Settings dialog and is modal to it, instead of
  staying hidden until Settings is closed.
- Cancelling "Update credentials..." no longer stores an empty credential. Previously it replaced the
  saved context with one that had no authentication info, which then broke TFVC change detection with a
  null-authentication error.

## [2.0.3] — 2026-07-17

Maintenance release, no new features. JetBrains periodically deletes platform APIs that were
"scheduled for removal", and a plugin that still calls them starts crashing on the next IDE
update. This release replaces almost all such calls (49 flagged usages down to 2), so the
plugin should survive platform 2026.2 and later. The two remaining warnings sit in the
checkout dialog, where the replacement API requires a rewrite of the dialog itself; that is
planned for a separate release.

### Changed

- Replaced platform APIs scheduled for removal throughout the TFVC and Git UI: progress
  dialogs, file chooser fields, action event lookups, the TFVC server tree (popup menu,
  speed search, data context), icons, tree colors, and the check-in environment.
- Proxy settings are now read through the current platform proxy API instead of the removed
  `HttpConfigurable`. One behavior change: proxy authentication is used whenever credentials
  are saved for the proxy host, since the old "Proxy authentication" checkbox no longer
  exists in the IDE settings.
- Project open and close events now come from a startup activity and a `ProjectCloseListener`
  instead of the removed `ProjectManagerListener`. In practice the status bar widget may show
  up a moment later after a project opens.

### Removed

- `BackCompatibleUtils`, a reflection helper for IDEA 2016 and older that had no callers left.

## [2.0.2] — 2026-07-11

Marketplace compliance release: replaces all Internal API and override-only API usages
flagged by the JetBrains Plugin Verifier so the plugin can pass Marketplace moderation.

### Fixed

- **Marketplace rejection (Internal API)** — replaced private platform calls in `IdeaHelper`,
  `ApplicationStartup`, `TFSContentRevision`, `RenameFileDirectory`, `DialogContentMerger`, and
  the build status bar (`StatusBarWidgetFactory` extension point instead of `StatusBar.addWidget`).
- CI `verifyPlugin` now fails on `INTERNAL_API_USAGES` and `OVERRIDE_ONLY_API_USAGES` to catch
  regressions before upload.

## [2.0.1] — 2026-07-11

Maintenance release after Marketplace listing approval. Renames the plugin for Marketplace
uniqueness, enables automated signed publishing, and improves TFVC error handling.

### Added

- **Automated JetBrains Marketplace publishing** in the release workflow: tag-driven releases now
  sign the plugin zip and upload it via `publishPlugin` when repository secrets are configured.
- **`commons-lang` 2.6** dependency for compatibility with future IntelliJ platform versions.

### Changed

- Plugin display name updated to **Azure DevOps Community** to avoid confusion with the unmaintained
  Microsoft plugin on JetBrains Marketplace.

### Fixed

- **Check-in failures with opaque errors** — `CheckinCommand` now surfaces `tf` stderr messages for
  easier debugging.
- **Reactive backend crashes on non-translatable server paths** — `TfsClient` handles
  `ServerPathFormatException` and filters paths the SDK cannot map.
- **Notification titles** — several TFVC error notifications no longer pass a redundant null title.
- **File permission handling** in `TfsFileUtil` for more reliable local workspace operations.

## [2.0.0] — 2026-07-08

First release of the revived community fork. The upstream Microsoft plugin (last targeting
platform 2021.2) is unmaintained; this release brings it back to life on the current platform,
with **TFVC in Rider** as the primary target.

### Added

- New plugin identity: `io.github.bayrakovskiy.azuredevops` (vendor Stanislav Bayrakovskiy). The
  fork installs independently of the original Microsoft plugin.
- GitHub Actions CI and tag-driven release automation (`v*` tags publish a GitHub Release with the
  plugin zip).
- New plugin icon (light + dark variants): an azure diamond badge with a branch glyph, echoing the
  palette of the original VSTS mark.

### Changed

- **Migrated to the IntelliJ Platform 2026.1** (`since-build 261`); verified compatible with
  Rider 2026.1.4 by the JetBrains Plugin Verifier. Roughly a hundred API-drift fixes across the
  codebase: notification, VFS-listener, tree-model, fetch, and starter APIs, among others.
- **Build modernized**: Gradle 9, IntelliJ Platform Gradle Plugin 2.x, JDK 21 (auto-provisioned via
  Gradle toolchains), Kotlin 2.1.
- **rd protocol upgraded to 2026.1.3** — the out-of-process reactive TFVC backend (hosting the TFS
  Java SDK) now runs on JDK 21 and speaks the current JetBrains rd protocol.
- `plugin.xml` modernized: application components replaced with an `AppLifecycleListener`,
  declarative `.tfignore` file type, declarative notification group.

### Fixed

- **Every reactive TFVC operation (rollback, check-in preparation, change detection) hung
  forever.** The rd 2026.1 generated `TfsModel.create()` no longer binds the model to the protocol,
  so the plugin↔backend handshake never completed. Both sides now use the `protocol.tfsModel`
  extension, which performs the actual binding.
- **`tf` CLI commands failed with "WARNING: A restricted method in java.lang.System has been
  called".** JBR 25 / JDK 24+ print native-access and `sun.misc.Unsafe` warnings to stderr, and the
  plugin treats any stderr output as a command failure. The TEE CLC JVM now runs with
  `--enable-native-access=ALL-UNNAMED --sun-misc-unsafe-memory-access=allow`, and JVM `WARNING:`
  lines are filtered out of the error stream.
- **Three "Class initialization must not depend on services" errors on first TFVC operation.**
  `ServerContextManager` restored saved server contexts (touching PasswordSafe) inside its
  singleton's static initializer, which platform 2026.1 forbids; restoration is now lazy.
- **IDE freeze when opening a TFVC project.** Root validation blocked the VCS mapping thread on a
  cold backend; `TfvcRootChecker` now answers from its cache ("valid if unknown") without calling
  the backend, while change detection still waits for real workspace mappings.
- **Deadlock when the TEE CLC EULA had not been accepted.** The EULA dialog was shown with
  `invokeAndWait` from a thread holding a read lock; it is now scheduled with `invokeLater`.

[2.0.12]: https://github.com/Bayrakovsky/azure-devops-intellij/releases/tag/v2.0.12
[2.0.11]: https://github.com/Bayrakovsky/azure-devops-intellij/releases/tag/v2.0.11
[2.0.10]: https://github.com/Bayrakovsky/azure-devops-intellij/releases/tag/v2.0.10
[2.0.9]: https://github.com/Bayrakovsky/azure-devops-intellij/releases/tag/v2.0.9
[2.0.8]: https://github.com/Bayrakovsky/azure-devops-intellij/releases/tag/v2.0.8
[2.0.7]: https://github.com/Bayrakovsky/azure-devops-intellij/releases/tag/v2.0.7
[2.0.6]: https://github.com/Bayrakovsky/azure-devops-intellij/releases/tag/v2.0.6
[2.0.5]: https://github.com/Bayrakovsky/azure-devops-intellij/releases/tag/v2.0.5
[2.0.4]: https://github.com/Bayrakovsky/azure-devops-intellij/releases/tag/v2.0.4
[2.0.3]: https://github.com/Bayrakovsky/azure-devops-intellij/releases/tag/v2.0.3
[2.0.2]: https://github.com/Bayrakovsky/azure-devops-intellij/releases/tag/v2.0.2
[2.0.1]: https://github.com/Bayrakovsky/azure-devops-intellij/releases/tag/v2.0.1
[2.0.0]: https://github.com/Bayrakovsky/azure-devops-intellij/releases/tag/v2.0.0
