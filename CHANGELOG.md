# Changelog [^1]


## Unreleased

[//]: # (Changed, Added, Removed, Fixed, Updated)

### Fixed
- The error for missing declarations no longer asks for
  `generateTypeScriptDefinitions()`, which the plugin already calls. It asks for
  `binaries.library()` or `binaries.executable()`, and says how to see which link
  task was chosen.


## [1.4.0] - 2026-12-26

### Changed
- The `fluxoBcvTs` extension is stable and no longer `@Incubating`. Until 2.0 no
  release removes or renames its properties, or changes what their values and
  unset defaults select.
- BCV applied to the root project now counts as present in a module that uses
  KGP `abiValidation`. There `preferEmbedded = false` selects BCV and its baseline
  layout, and BCV before 0.15 always does. Both used KGP's layout before, so run
  `apiDump` and review the moved baselines.

### Added
- JS-only, JVM + JS and Android KMP + JS modules can use
  [root-applied BCV](README.md#how-to-use). Run the module's `apiDump` and
  review any new TypeScript baselines before enabling CI checks.

### Fixed
- Collecting declarations preserves the previous output on a read failure and
  avoids truncating files linked to it. Malformed UTF-8 fails validation instead
  of silently becoming replacement characters.
- Removing the last JS export on Kotlin 2.5 now produces an empty baseline and
  a reviewable diff. Switching module formats no longer leaves the previous
  declaration in Kotlin's dedicated generator directory.
- Missing inputs and ambiguous declaration files fail collection instead of
  reusing stale output or taking the first path.
- A check can read a new baseline written in the same Gradle invocation.
- `apiCheck` rejects a TypeScript baseline that points to the generated file.
  Otherwise a changed API could pass by comparing the file with itself.
- `apiDump` leaves identical TypeScript baselines untouched. It replaces each
  changed file atomically and fails if the filesystem cannot do so.
- `jvmApiDump` leaves TypeScript baselines alone even when legacy BCV syncs
  the shared API directory. It no longer builds JS or Wasm to dump the JVM API.
- `jvmApiCheck` skips TypeScript cleanup when BCV writes a single JVM file.
- JS targets whose names contain `wasi` now get TypeScript checks. Wasm targets
  use the backend reported by Kotlin when available.


## [1.3.3] - 2026-12-25

### Fixed
- The error shown when no validator is found linked to the BCV setup guide, which
  applies BCV to the root project, where this plugin does not see it. It now says
  to move BCV into the module.

### Changed
- **The license is now [MITNC 1.1](https://github.com/fluxo-kt/fluxo-bcv-js/blob/v1.3.3/LICENSE)
  (MIT + No Capture) instead of Apache 2.0.**
  Everyone may use, change and sell the plugin except AI labs that section 2(a)
  excludes. The license has no standard SPDX identifier, so an automated license
  check may need an exception for it. Versions up to 1.3.2 stay under Apache 2.0.
- The Plugin Portal now lists the plugin as compatible with Gradle Isolated
  Projects. Its behaviour is unchanged. Kotlin itself supports them in
  multi-module JS and Wasm builds only as a preview, from 2.5.20-Beta1
  ([KT-80311](https://youtrack.jetbrains.com/issue/KT-80311)): apply the
  `org.jetbrains.kotlin.ecosystem` settings plugin and set
  `kotlin.npmIsolatedProjectsSupport=Preview`. Apply the external BCV plugin
  in each module: applied to the root project, BCV itself breaks them.


## [1.3.2] - 2026-12-24

### Fixed
- Convention plugins (`buildSrc` or an included build with `kotlin-dsl`) can
  now reference `FluxoBcvTsPlugin` and `FluxoBcvTsExtension` on every
  supported Gradle, 7.6 included. Before, Gradle older than 8.3 refused the
  plugin's jar ("Module was compiled with an incompatible version of Kotlin")
  unless the build added `-Xskip-metadata-version-check`. The two types are now
  Java, so the Kotlin version this plugin is built with no longer affects
  your build. Names and signatures are unchanged.

### Updated
- java-diff-utils 4.18, the plugin's only runtime dependency.
- Tested with Kotlin up to 2.5.20-Beta1 and Gradle 9.9.4.


## [1.3.1] - 2026-11-28

### Fixed
- Kotlin 2.5: the `.d.ts` API dump and check found no declarations
  ("No generated Kotlin TS definitions found"), because KGP 2.5 writes
  them in a separate `…GenerateTypeScriptDefinitions` task instead of the
  link task. The plugin now reads that task's output and runs after it.
  Note that Kotlin 2.5 emits class members in a different order, so
  existing `.d.ts` baselines need one `apiDump`.

### Updated
- Tested with Kotlin up to 2.5.0-RC2 and Gradle 9.9.3.


## [1.3.0] - 2026-10-07

### Changed
- **Breaking:** with both the external BCV plugin and KGP-embedded
  `abiValidation` active and `preferEmbedded` unset, embedded mode now
  drives the `.d.ts` pipeline (it was external). Such projects' baselines
  move to KGP's dump directory, per target (`api/ts/`, `api/wasmTs/`):
  run `apiDump` once and delete the old `.d.ts` files, or keep the
  previous layout with `preferEmbedded = false`. A missing baseline now
  says this. Embedded mode is still refused, with a warning, next to an
  external BCV older than 0.15. The per-build "consider
  `preferEmbedded`" hint is gone.
- `FluxoBcvTsExtension` stays `@Incubating`; its removal is now targeted
  for 1.4.0, because this release changes what `preferEmbedded` does.


## [1.2.0] - 2026-10-06

### Changed
- A target with both `binaries.library()` and `binaries.executable()`
  now links only the library binary for its `.d.ts` API tasks (both
  emit the same declarations), instead of linking both and logging a
  false "ambiguous" error. `binaries.library()` alone is supported too.
  Link tasks now come from the target's own binaries, so a target no
  longer picks up another JS target's link task whose name contains
  its own (e.g. `jsLibrary` for `js`).
- **Breaking:** embedded mode now owns the whole `.d.ts` pipeline, not
  just the lifecycle line: baselines live in KGP's dump directory in the
  per-target layout (`api/ts/`, `api/wasmTs/`), and BCV's
  `apiDumpDirectory`, `ignoredProjects` and `validationDisabled` no longer
  apply. This moves baselines when upgrading with `preferEmbedded = true`,
  with a custom `abiValidation { referenceDumpDir }`, or in a subproject
  that enables `abiValidation` while BCV is applied only to the root
  project (the plugin sees BCV only where it is applied). In
  those projects run `apiDump`, commit the new files and delete the old
  `.d.ts` baselines.
- The `fluxoBcvTs` extension stays `@Incubating`; its stability target
  moves to 1.3.0.

### Added
- The Plugin Portal listing declares configuration-cache support;
  isolated projects are declared unsupported.
- Published artefacts carry PGP signatures (`.asc`) next to the Sigstore
  bundles.

### Updated
- Tested with Kotlin up to 2.5.0-Beta1, BCV up to 0.18.2, and Gradle
  7.6.6, 8.14.5 and 9.8.0.
- `java-diff-utils` 4.12 → 4.17, the plugin's only runtime dependency.
  When the external BCV plugin is also applied, Gradle resolves one
  version for both; BCV 0.14+ uses only APIs unchanged in 4.17.

### Fixed
- No `.d.ts` API tasks were registered for JS/Wasm targets whose build
  script already calls `generateTypeScriptDefinitions()`, so `apiCheck`
  passed without comparing anything. A JS/Wasm target that still gets
  no tasks now logs a warning with the reason.
- Crash (`NoClassDefFoundError: kotlin/enums/EnumEntriesKt`) on Gradle
  7.6–8.1, whose embedded Kotlin stdlib predates `kotlin.enums`. The
  supported Gradle 7.6+ floor is now tested on Gradle 7.6.6.
- `apiDump` failed with `NoClassDefFoundError:
  kotlinx/validation/ApiValidationExtension` under configuration cache
  in projects using only KGP-embedded `abiValidation` (no external BCV).
- Configuration failed with `Task with name 'androidApiBuild' not found`
  when the only JVM/Android target had no BCV tasks (e.g. an AGP
  Kotlin Multiplatform Android target, or a target disabled by CI target
  filtering). The baseline layout now follows the committed baselines.
- When several declaration files were found, the one dumped depended on
  filesystem order; it is now the first by path on every machine.
- Embedded mode ignored a custom `abiValidation { referenceDumpDir }`
  and always used `api/`; it now keeps the `.d.ts` baselines there.
- `preferEmbedded = true` is ignored, with a warning, when an external
  BCV older than 0.15 is also applied: its `apiDump` syncs the whole
  dump directory and would delete the embedded-mode baselines.
- The lifecycle line is printed whenever configuration runs, so a build
  that reuses a configuration-cache entry prints none; the docs claimed
  every build invocation.
- On Kotlin 2.3, every Kotlin Multiplatform project counted as using
  KGP-embedded `abiValidation`, because KGP 2.3 creates its ABI tasks in
  every project: `preferEmbedded = true` moved the `.d.ts` baselines to a
  validator that was off, and a project with no validator ran instead of
  reporting it. Kotlin 2.2/2.3 now go by `abiValidation`'s `enabled` flag.
- The setup hints suggested `abiValidation { enabled.set(true) }`, which
  does not compile on Kotlin 2.4+; they now give the form for each version.
- `./gradlew apiDump apiCheck` (or `apiDump check`) failed Gradle's task
  validation: the `.d.ts` check read the baseline the dump writes, with
  no order declared between them.
- `apiCheck` could fail with "Input file does not exist" in a project with
  one JVM target and the external BCV: the `.d.ts` file removed before
  BCV's check was still seen as present, so it was not rebuilt.


## [1.1.0] - 2026-05-18

### Added
- **Dual-mode support** — the plugin now activates on **either**
  trigger source: the external KotlinX [BCV][bcv] plugin (1.0.x
  behaviour) **or** KGP-embedded `kotlin { abiValidation { } }`
  (Kotlin 2.2+, opt-in via `@OptIn(ExperimentalAbiValidation::class)`).
  See README's "Dual-mode usage" section for the embedded-only setup.
- New public `FluxoBcvTsExtension` (DSL key `fluxoBcvTs { }`, marked
  `@Incubating`) with two `Property<Boolean>` knobs:
  - `preferEmbedded` — null/AUTO (default) prefers external on
    coexistence with a one-shot migrate-to-embedded recommendation;
    `true` forces embedded; `false` forces external. Falls back
    silently if the preferred source isn't available.
  - `wireToKgpAbi` — when `true`, registers this plugin's umbrella
    `:apiCheck` as a dependency of KGP's `:checkKotlinAbi`. Default
    `false` (the umbrella `:check` task already triggers `:apiCheck`).
- Machine-parseable lifecycle observable:
  `[fluxo-bcv-ts] trigger=external|embedded preferEmbedded=auto|true|false`
  printed exactly once per build invocation when the pipeline fires.
- SLSA provenance via [Sigstore](https://www.sigstore.dev/) keyless
  signing — every release attaches per-publication Sigstore bundles
  (`*.sigstore.json`, sigstore-java v2.x format) as GitHub Release
  assets covering plugin JAR, sources, javadoc, module metadata, and
  both POMs (main + plugin marker); cosign-verifiable identity-anchored
  to `release.yml@refs/tags/v*`. Plugin Portal and Maven Central don't
  host bundle siblings — GitHub Releases is the canonical distribution
  point.
- OSSF [Scorecard](https://github.com/ossf/scorecard) workflow —
  weekly + push-to-main analysis; SARIF results surface in GitHub
  Code Scanning.
- Three new composite-build smoke modules:
  - `checks/kgp-only/` — KGP-embedded path only, no external BCV.
  - `checks/dual/` — both validators active; parametrised
    `preferEmbedded` sweep (auto/true/false) in CI.
  - `checks/middle/` — matrix interior (Kotlin 2.2.21, BCV 0.16.3).
- `actionlint`, `dependency-review`, and `dependency-submission`
  workflows (sibling-aligned with `fluxo-kmp-conf`).

### Changed
- **Compat matrix**: external BCV now supports the full _0.8 - 0.18.1_
  span (frozen ceiling — external BCV is [no longer maintained
  upstream](https://github.com/Kotlin/binary-compatibility-validator/tree/0.18.1)).
  Kotlin still _1.7.22+_; Gradle consumer floor _7.6+_. CI exercises
  the matrix top against `Kotlin 2.4.0-RC` via `checks/latest`.
- Reflective KGP/BCV compat layer (`CompatibilityUtils.kt`) is now
  fully reflective for `KotlinJsIrLink.mode`, `JsIrBinary.generateTs`,
  and `modeProperty` — survives the Kotlin 2.3 ERROR-level deprecation
  and the likely Kotlin 2.4+ physical-symbol removal.
- `safe { }` shim narrowed from `catch (Throwable)` to
  `catch (LinkageError | ReflectiveOperationException | RuntimeException)`
  — VM-fatal errors (OOM, StackOverflow, AssertionError) now propagate.
- KGP-embedded `abiValidation` detection is **task-based** (probes
  `tasks.names` for `checkKotlinAbi`/`updateKotlinAbi`) rather than
  extension-shape-based, surviving the Kotlin 2.4-RC removal of the
  `abiValidation.enabled` property.
- Migrated `com.gradle.enterprise` → `com.gradle.develocity 4.4.1`
  (lazy `termsOfUse*.set()` DSL, `publishing.onlyIf { false }`
  restores opt-in scan publishing).
- All GitHub Actions SHA-pinned via `actions-up`; third-party actions
  pinned at their resolved commits; CodeQL action bumped to v4.35.5;
  CI matrix JDK 17 → 21 LTS.
- `gradle.properties` now enforces `kotlin.jvm.target.validation.mode=error`
  — Kotlin/Java JVM target mismatch is a build-time hard fail at
  config time, protecting the `javaLangTarget=1.8` invariant for
  the `kotlinMin=1.7.22` consumer floor.
- CI hardening sweep (sibling-aligned with `fluxo-kmp-conf`):
  - `build.yml`: `permissions.contents` downgraded from `write` to
    `read`; new workflow-level `concurrency` block cancels superseded
    matrix runs (saves runner minutes on rapid PR iteration).
  - `pr-baseline.yml`: replaced `git push --force` with
    `--force-with-lease=ref:sha` — race-protected against concurrent
    contributor pushes between workflow checkout and baseline push.
  - `clear_cache.yml`: added `step-security/harden-runner` with
    `egress-policy: block` allowlisting only `api.github.com:443`.
  - `pr-clean-cache.yml`: pinned the `gh-actions-cache` extension
    install to `--pin v1.0.4` (removes a silent supply-chain
    surface).
  - New `dependency-submission.yml` workflow: dedicated graph
    submission on default-branch pushes only. Decouples
    graph-submit failures from the build-matrix outcome and
    enabled the build.yml `contents:read` tightening above.

### Fixed
- **Publish-time main POM regression** — fluxo-kmp-conf 0.14.x's
  `PluginMavenPublication` stopped wiring
  `<name>/<description>/<url>/<inceptionYear>/<licenses>/<developers>/<scm>`
  into the main POM (1.0.x shipped with all of them). Restored
  inline via `publishing.publications.withType<MavenPublication> {
  pom { ... } }`. Plugin Portal accepts incomplete POMs but Maven
  Central / Sonatype OSSRH do not — restoring keeps the door open
  for a 1.2.0 Central publication path and is industry-best-practice
  regardless.
- **Main artifactId restored to `fluxo-bcv-ts`** — same fluxo-kmp-conf
  0.14.x surface change started rewriting `artifactId = projectName`,
  which would have shipped 1.1.0 as `io.github.fluxo-kt:plugin`
  (a meaningless coordinate that could collide with anything in the
  group). 1.0.x's `io.github.fluxo-kt:fluxo-bcv-ts` contract is
  preserved. Plugin-block consumers are unaffected (marker
  indirection routes the resolution); direct-Maven-coord consumers
  stay aligned with 1.0.x.
- **`project.version` propagation fix** — fluxo-kmp-conf 0.14.x
  configures its own `publicationConfig.version` (which targets the
  main publication only) but does NOT propagate the value back to
  `project.version`. The auto-generated plugin marker POM (which
  Plugin Portal uses to resolve `plugins { id("...") }` requests)
  reads `project.version` directly, so without an explicit
  assignment the marker shipped as `<version>unspecified</version>`.
  Set `version = pluginVersion` after `fkcSetupGradlePlugin`.
- **Sigstore signing local-publish blocker** — `dev.sigstore.sign`
  auto-wires `sigstoreSign*Publication` tasks into every
  `MavenPublication`'s publish chain, which made
  `./gradlew :plugin:publishToMavenLocal` block on a browser-OIDC
  prompt. Gated the tasks on `RELEASE=true` env var (matching
  release.yml) and marked them
  `notCompatibleWithConfigurationCache(...)` because the upstream
  v2.0.x task captures a `DefaultProject` reference. Local dev can
  force-test signing via `RELEASE=true ./gradlew ...`.
- **`gradlePlugin.{website,vcsUrl}` not propagated by fluxo-kmp-conf
  0.14.x** — `setupPublication` (`SetupPublication.kt:89`) defaults
  `useVanniktechPublish = true` and short-circuits via
  `loadPluginStaticallyError` (just `logger.e(…)`, no throw) when
  the Vanniktech maven-publish plugin isn't applied. The legacy
  `setupPublicationGradlePlugin` path (which would have wired
  `website`/`vcsUrl`) never runs, leaving the
  `GradlePluginDevelopmentExtension` properties unset.
  `com.gradle.plugin-publish` 2.x validates both at task-execution
  time, hard-failing `publishPlugins` with
  `IllegalArgumentException: Website URL not set` — a CI-only surface
  invisible to `:publishToMavenLocal`. Surfaced inside the first
  v1.1.0 release.yml run after the signed tag was pushed. Fix: direct
  `pluginExt.website.set(…)` / `pluginExt.vcsUrl.set(…)` adjacent to
  the existing id workaround, matching the same pattern that backs
  the manual POM and artifactId workarounds.

### Added (build defense-in-depth)
- New `verifyPluginPortalMetadata` Gradle task — sibling-aligned with
  `fluxo-kmp-conf`'s `VerifyPluginPortalMetadataTask`. Asserts at
  config time that `gradlePlugin.{website,vcsUrl}` + plugin
  declaration (id / displayName / description / implementationClass
  / tags) + `project.version` are all populated. Wired as a
  dependency of `:check` (PR/push gate), `:publishPlugins`, and every
  `sigstoreSign*` task — eliminates the class of CI-only release-time
  metadata regressions for all the fluxo-kmp-conf 0.14.x gaps we
  manually patch above.
- `release.yml` is now idempotent against Plugin Portal duplicates.
  A pre-`publishPlugins` probe step checks whether the tagged
  version already exists on `plugins.gradle.org/m2/...`; if yes,
  the upload step is skipped and Sigstore signing runs via an
  alternate path. OIDC identity stays `release.yml@refs/tags/v*`,
  so consumer cosign verification is unaffected. Eliminates the
  failure class "tag pushed, publish succeeded, downstream step
  failed → can't safely re-push the same tag." Tag deletion +
  re-push is now a fully recoverable operation.
- Sigstore bundle attach step now matches `*.sigstore.json` /
  `*.sigstore.bundle` / `*.sigstore` via alternation, future-proof
  against sigstore-java's extension flips across major versions.
- Version-parser bug in `isVersionGreaterThanOrEqual` — pre-release
  suffixes like `1.7.22-Beta1` were incorrectly rejected against
  the floor when the suffix sat on the differentiating numeric
  position. Replaced the bespoke parser with
  `org.gradle.util.GradleVersion.baseVersion`.
- `KOTLIN_MIN_VERSION` is now code-generated from
  `libs.versions.toml::kotlinMin` — drift between source and matrix
  is impossible by construction.
- Wasm-JS target's `.d.mts` (ECMAScript Module form) declarations are
  now recognised alongside `.d.ts` — Kotlin/Wasm-JS started emitting
  `.d.mts` somewhere in the 2.x lineage; the dump output stays
  canonical `.d.ts`.
- `jitpack.yml` and the README's JitPack snippet referenced the
  pre-rename subproject path (`:fluxo-bcv-js:publishToMavenLocal`,
  `useModule("...:fluxo-bcv-js:...")`); both now use `:plugin:`.
- Obsolete `systemProp.org.gradle.internal.publish.checksums.insecure`
  flag removed (originated from a 2023 Sonatype OSSRH workaround,
  no longer applicable). `gradle.properties` cleaned of redundant
  Kotlin incremental flags and the deprecated `org.gradle.unsafe.watch-fs`
  alias of `vfs.watch`.

### Removed
- The `KotlinApiCompareTask`-wrapping branch in `ConfigureTsApiTasks.kt`
  — replaced by exclusive use of the plugin's own `KotlinTsApiCompareTask`
  (a JVM-side `java-diff-utils`-based comparator that works against
  every supported BCV version). The wrapping path was unsound across
  the BCV 0.8 - 0.18 surface drift.
- `DBG` debug-logging constant — diagnostics now route through
  Gradle's logger (`./gradlew apiCheck --debug` surfaces drift).
- `gradle-wrapper-validation.yml` workflow — folded into
  `gradle/actions/setup-gradle@v6` (`validate-wrappers: true`).

### Updated
- **bump Kotlin to _2.3.21_** (build-side; `kotlinLatest = 2.4.0-RC`
  drives the matrix top via `checks/latest`).
- **bump latest supported [BCV][bcv] to _0.18.1_** (frozen ceiling).
- bump Gradle wrapper to _9.5.1_ (SHA-pinned).
- bump `fluxo-kmp-conf` to _0.14.1_; bump `Dokka` to _2.2.0_;
  bump `gradle-plugin-publish` to _2.1.1_; bump `gradle-doctor` to
  _0.12.1_; bump `android-lint` from _8.6.0-alpha05_ to _9.2.1_
  stable.
- Tightened CC: `org.gradle.configuration-cache.problems=fail`,
  `max-problems=0` — the root build now refuses to ship with any
  configuration-cache violation.


## [1.0.0] - 2024-06-10

### Updated
- **bump Kotlin to _2.0.0_**.
- **bump minimal supported Kotlin version to _1.7.22_**!
- **bump latest supported [BCV][bcv] to _0.15.0-Beta.2_**.

### Changed
- change JS in the plugin name and class package to TS. Plugin ID is unchanged!

### Added
- add support for the configurable api dump directory appeared in [BCV][bcv] _0.14.0_.

### Changed
- Rename "JS" references to "TS" to avoid collisions with [BCV][bcv] _0.15.0_.
  Changed task names, log messages, and documentation.


## [0.3.0] - 2024-04-28

### Updated
- **bump [BCV][bcv] to _0.14.0_**.
- bump Kotlin to _1.9.23_.
- bump Gradle to _8.7_.
- bump `dependency-guard` to _0.5.0_.
- bump `fluxo-kmp-conf` to _0.8.0_.

### Changed
- change the minimum tested Gradle version to `7.6`.


## [0.2.0] - 2023-09-16

_Minor update release._

### Changed
- Update the [README.md](README.md).
- Bump build and CI dependencies.


## [0.1.0] - 2023-05-25

🌱 _First stable release._

### Added
- Add Kotlin/TypeScript API support to the KotlinX [Binary Compatibility Validator][bcv] based on the generated TS definitions.
  Fixes [Kotlin/binary-compatibility-validator#42](https://github.com/Kotlin/binary-compatibility-validator/issues/42)
- Add support for Kotlin/JS non-KMP projects.
- Add compatibility with [BCV][bcv] 0.8+
- Add line endings normalization for TS definition files.
- Add documentation and usage examples.


## [0.0.1-rc] - 2023-05-25

🌱 _Initial `fluxo-bcv-js` pre-release in the [Gradle Plugin Portal](https://plugins.gradle.org/plugin/io.github.fluxo-kt.binary-compatibility-validator-js)._


## Notes

[1.4.0]: https://github.com/fluxo-kt/fluxo-bcv-js/releases/tag/v1.4.0
[1.3.3]: https://github.com/fluxo-kt/fluxo-bcv-js/releases/tag/v1.3.3
[1.3.2]: https://github.com/fluxo-kt/fluxo-bcv-js/releases/tag/v1.3.2
[1.3.1]: https://github.com/fluxo-kt/fluxo-bcv-js/releases/tag/v1.3.1
[1.3.0]: https://github.com/fluxo-kt/fluxo-bcv-js/releases/tag/v1.3.0
[1.2.0]: https://github.com/fluxo-kt/fluxo-bcv-js/releases/tag/v1.2.0
[1.1.0]: https://github.com/fluxo-kt/fluxo-bcv-js/releases/tag/v1.1.0
[1.0.0]: https://github.com/fluxo-kt/fluxo-bcv-js/releases/tag/v1.0.0
[0.3.0]: https://github.com/fluxo-kt/fluxo-bcv-js/releases/tag/v0.3.0
[0.2.0]: https://github.com/fluxo-kt/fluxo-bcv-js/releases/tag/v0.2.0
[0.1.0]: https://github.com/fluxo-kt/fluxo-bcv-js/releases/tag/v0.1.0
[0.0.1-rc]: https://github.com/fluxo-kt/fluxo-bcv-js/releases/tag/v0.0.1-rc

[bcv]: https://github.com/Kotlin/binary-compatibility-validator

[^1]: Uses [Common Changelog style](https://common-changelog.org/) [^2]
[^2]: https://github.com/vweevers/common-changelog#readme
