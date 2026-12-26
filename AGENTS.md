# AGENTS.md — fluxo-bcv-js

Tiny single-purpose Gradle plugin: adds TypeScript `.d.ts` API dump/check
support to KotlinX Binary Compatibility Validator (BCV) for Kotlin/JS and
Kotlin/Wasm-JS. Stop-gap until upstream BCV ships JS support
(Kotlin/binary-compatibility-validator#42). Public surface: `FluxoBcvTsPlugin` and
`FluxoBcvTsExtension` in `fluxo.bcvts`, both Java. Plugin ID:
`io.github.fluxo-kt.binary-compatibility-validator-js`.

## Vibe & principles
- **Compatibility is the product.** Must work across BCV `bcvMin`–`bcvLatest`
  (upstream in maintenance mode) × Kotlin `kotlinMin`–`kotlinLatest` (the
  newest preview, in `checks/latest`) × Gradle 7.6+ (keys in
  `gradle/libs.versions.toml`). Plus the embedded
  KGP `abiValidation { }` path since 1.1.0 (Kotlin 2.2+).
  Reflection + `safe { }` shims in
  `CompatibilityUtils.kt` are *intentional, not a smell*. New KGP/BCV API
  access → add a `*Compat` accessor with `safe { }` fallbacks and a KDoc
  `@see` to the upstream symbol; never call newer APIs directly.
- **Stop-gap by design.** Built originally for the Fluxo state-management
  framework, then published. Should be deletable the day upstream BCV adds
  JS support — keep the seam clean, don't grow scope. *Exit path*: when
  upstream covers JS/Wasm-JS `.d.ts` declarations (in practice KGP-embedded
  ABI validation, since external BCV only gets bug fixes; JVM + KLIB only as
  of Kotlin 2.5.0-Beta1), this plugin should become a thin delegator or be
  removed — verify the eventual upstream API before deciding.
- **Don't fight BCV; integrate.** Re-use BCV task names/groups; piggy-back
  on `apiDump`/`apiCheck` lifecycle. Custom tasks only where reflection
  into `KotlinApiCompareTask` would be too brittle.
- **Everything a consumer's build can reference is Java
  (`src/main/java`); the implementation is Kotlin and `internal`.** Consumer
  build logic is compiled by the Kotlin embedded in the CONSUMER's Gradle, which
  rejects a jar holding metadata of a newer Kotlin. With no metadata on the
  public types and no `.kotlin_module` in the jar, this build's compiler and
  language version move freely. NEVER add a public Kotlin declaration: it ties
  consumers' Gradle to our compiler again. `checks/js-only/convention-plugin`
  fails when that happens.
- **CC-friendly Kotlin DSL.** Configuration cache is on. Capture
  providers/values into local vals; never close over `Project`/`Task` in
  `doLast` blocks.
- **Licensed under MITNC 1.1 (`LICENSE`). Adapting code from BCV, KGP or any
  other project? Put its copyright and license in the file header in the same
  change, as `TargetConfig.kt` does**, or we ship it without the notice its
  license requires. `NOTICE` holds BCV's credit and Apache text; the jars carry both files.
- **Conventional Commits, flat history, `--ff-only` merges.** See
  `CONTRIBUTING.md` for full rules.
- ⚠ **If something surprises you while working here: tell the user AND add
  a bullet to "Surprises & gotchas" below**, so the next agent doesn't
  re-pay the cost.

## Layout (load-bearing only)
- `fluxo-bcv-js/` — the plugin module. `settings.gradle.kts` does
  `project(":fluxo-bcv-js").name = "plugin"`, so **Gradle path is
  `:plugin`** (verified via `./gradlew projects`). The dir is still
  `fluxo-bcv-js/`; local build outputs are `plugin.api` / `plugin-*.jar`.
  **The *published* Maven artifactId is `fluxo-bcv-ts`** (fluxo-kmp-conf
  derives it from the plugin name), so the JitPack coordinate is
  `…fluxo-bcv-js:fluxo-bcv-ts:<ver>`, NOT `:plugin:` (that's the Gradle *task*
  path / local jar name). README's JitPack `useModule` must use the published
  artifactId — `:plugin:` 404s on JitPack (shipped broken in 1.1.0). Its
  version is the tag name (`v1.3.0`): JitPack builds each requested
  version string once and keeps a failed result, and only the repo owner
  can delete it on jitpack.io. After a release, fetch the README's exact
  coordinate's `.pom` from jitpack.io; it must return 200. The Portal
  consumer uses `plugins { id(…) version }` (the plugin id), never this raw
  coordinate. Run `bun checks/released.ts` after publication to exercise
  the README examples and reject planted drift through both repositories.
- `fluxo-bcv-js/src/main/{java,kotlin}/fluxo/bcvts/` — public types in Java,
  implementation in Kotlin, single package.
- `fluxo-bcv-js/api/plugin.api` — JVM API baseline of the plugin itself.
- `checks/latest/` — composite-build smoke, newest Kotlin+BCV, KMP
  (`jvm + js + wasmJs + wasmWasi`; no native target, see its build script), root's Gradle.
- `checks/middle/` — matrix interior (`kotlinMiddle` + `bcvMiddle`, its own
  Gradle wrapper). Catches drift between floor and ceiling. Its CI lane adds
  two rows (build script explains): `-PbcvVersion=0.14.0` tests JVM dump isolation
  and the COMMON cleaner on a BCV that needs it, and `-PembeddedRow` tests
  KGP 2.2/2.3 embedded mode's `legacyDump.referenceDumpDir`.
- `checks/kgp-only/` — embedded-only path: KGP `abiValidation { }`,
  NO external BCV. Validates dual-mode trigger + `DirConfig.TARGET_DIR`.
- `checks/dual/` — both validators active; `checks/dual/sweep` (CI's dual
  lane) runs `-PpreferEmbedded={auto,true,false}` and asserts the lifecycle
  line plus the baseline layout (`api/` external, `api/ts/` embedded). It also
  changes source exports to force JVM and TS diffs, and runs configuration-only rows for setups no cell builds: BCV 0.14
  (`-PbcvVersion`), Kotlin 2.3 (`-PkotlinVersion`), via overrides in its
  `settings.gradle.kts`, and external BCV without `abiValidation { }`
  (`-PexternalOnly`), which must stay external because the both-active
  default would otherwise move its baselines. Keep new contract checks in the sweep.
- `checks/js-only/` — floor smoke (`bcvMin`, `kotlinMin`, legacy
  `kotlin("js")` plugin, the Gradle 7.6.x floor on JDK 17). Gradle 7.6 cannot
  build the plugin (KGP 2.x, plugin-publish 2.x), so this cell resolves the
  PUBLISHED plugin from `fluxo-bcv-js/build/checks-repo`: run
  `./gradlew :plugin:publishAllPublicationsToChecksRepository` first, or it
  tests a stale jar.
- `checks/isolated/` — Gradle Isolated Projects, configuration only, through its
  `sweep`; runs at the end of CI's `js-only` lane. It backs the Portal's `isolatedProjects` flag: never read or change
  another project from the plugin (`rootProject`, `parent`, `allprojects`; use
  `rootDir` for the root folder). When red, first check whether the violation
  names our plugin: Kotlin's own JS support is a preview (KT-80311).
- Use `checks/dual/sweep` for dual validation. Resolve a fresh local publication
  once per sweep to avoid rebuilding the composite for each case. Direct
  Gradle calls still include the source for baseline refreshes.
- **`checks/{latest,dual,kgp-only,isolated}` symlink `gradle`/`gradlew`/`gradlew.bat`
  → their `../../` root copies** (they run root's Gradle, so they share its
  wrapper — no committed jar of their own); `js-only` and `middle` pin
  different Gradle versions so keep their own wrappers. The
  symlinked modules look wrapper-less in `git ls-files` but run fine —
  NEVER "fix" that by committing jars (duplicate binary, desyncs their
  Gradle version from root).
- **`checks/{latest,middle,kgp-only,dual,isolated}/gradle.properties` symlink
  `checks/gradle.properties`**: strict configuration cache (problems fail the
  build), build cache, parallel — consumer builds must fail on a plugin CC
  problem before a user hits it. Never link them to the root
  `gradle.properties`: its `kotlin.stdlib.default.dependency=false` is right
  for the plugin jar and strips the stdlib from KMP consumer modules.
  `js-only` has none (Gradle 7.6 + Kotlin 1.7 is not a CC-supported pair).
- `gradle/libs.versions.toml` — version matrix. `bcv`/`bcvMin`/`bcvLatest`
  and `kotlin`/`kotlinMin`/`kotlinLatest` drive both the plugin and the
  check modules.
- `updateBaseline` (sh, executable) — single canonical baseline refresh.
  **Recurses** into all `checks/*` modules; for `checks/kgp-only` it
  also refreshes KGP's KLIB ABI via `updateKotlinAbi`.
- `detekt.yml`, `.editorconfig` — style. `ktlint_official`, 100-col Kotlin,
  4-space indent, trailing comma allowed.

## Source files (key ones)
- `FluxoBcvTsPlugin.java` — entry, delegates to `TsApiValidation.kt`, which waits for KMP or legacy KJS, then in
  `afterEvaluate` `resolveTrigger` picks the validator (external BCV or
  KGP-embedded, per `preferEmbedded`, with the BCV < 0.15 safety refusal),
  prints the lifecycle line and passes the chosen BCV settings to `configureTsApiTasks` (null for KGP).
  Logs errors when prerequisites are missing.
- `ConfigureTsApiTasks.kt` — the brains. Builds task graph, target
  detection, `DirConfig` selection, BCV `COMMON`-strategy workaround.
  Embedded mode ignores BCV entirely (`bcv = null`, `TARGET_DIR`, baselines
  in KGP's `referenceDumpDir`). The lazy wiring FIXME lives in `TsApiValidation.kt`.
- `CompatibilityUtils.kt` — reflective compat shims for KGP/BCV API drift.
  All access wrapped in `safe { }`. Add new shims here, not inline.
- `KotlinTsApiBuildTask.kt` — collects one `.d.ts` or `.d.mts` from the
  selected generator or link task, normalises CRLF → LF, ensures
  one trailing newline for nonempty APIs. Empty APIs use zero bytes.
- `KotlinTsApiDumpTask.kt` — only the TS dump may replace a TS baseline.
  Keep the atomic replacement shared with the collector to protect linked files.
- `KotlinTsApiCompareTask.kt` — `@CacheableTask`. Compares via
  `java-diff-utils` unified diff; uses `lines()` (CRLF-safe). Keep the
  baseline path as `@InputFiles` so a missing file reaches the migration hint.
- `GradleUtils.kt` — `maybeRegister()`, `task<T>()`. Use these.
- `ValidateKotlinVersion.kt`, `FluxoBcvTsState.kt`, `DirConfig.kt`,
  `TargetConfig.kt` — small/structural; purpose evident from filename.

## Tasks the plugin creates
- `check` must reach `apiCheck` and the target comparisons through the plugin.
  Inspect the consumer graph. Adding those dependencies in a fixture masks
  broken wiring. Use `apiDump` to refresh baselines. There is no umbrella `apiBuild`.
- Per JS/Wasm target: `${targetTsName}ApiBuild`, `…ApiDump`, `…ApiCheck`.
  `targetTsName` = `ts` for bare `js`; replaces `js`→`Ts` in mixed names;
  else appends `Ts`.
- Keep `${bcvCheck}TsCompatCleaner` and its ordering for a legacy directory
  sync in `DirConfig.COMMON`. A shared path alone does not require cleanup.

## Common commands
Every cell but `js-only` runs its Gradle daemon on **JDK 21** whatever the
shell's JDK, because `gradle/gradle-daemon-jvm.properties` (linked from
`checks/middle`) sets it: never delete it or raise it past 21. On a newer JDK
the matrix cells fail with errors that look like plugin defects (an older
Kotlin cannot parse the JDK's version string, BCV cannot read the class
files). `js-only` needs 17, see **JDKs**.
**Changed anything in `fluxo-bcv-js/src/main`, even one line? It is done only when
`bun checks/all.ts` is green.** It runs a fresh copy of this folder, uncommitted
files included, as CI does. A cell run by hand reuses Gradle's history and can
pass where CI fails. Local lanes include setup time. Investigate
warnings over four minutes and fix runs over five before accepting a result.
`./gradlew check` builds against ONE Kotlin, BCV
and Gradle, so it cannot see a break in the range this plugin promises.
```sh
bun checks/all.ts                # every CI lane: root + all version cells
bun checks/all.ts dual middle    # only these lanes, while iterating
./gradlew check                  # root module only: build, lint, its own API
./gradlew :plugin:apiDump        # refresh plugin.api after API change

./updateBaseline                 # refresh ALL baselines (root + checks/*)
                                 # api dumps + dependency-guard
                                 # + detekt + lint
```
Running one cell by hand? Take its command from `build.yml`, with ITS OWN wrapper
(root `./gradlew -p checks/<cell>` runs ROOT's Gradle on it). `checks/dual` and
`checks/isolated` pass or fail only through their `sweep`: `check` in `dual` fails on a
klib.api baseline the cell deliberately does not commit, and a plain run of
`isolated` passes on a violation.
For local consumer tests use the isolated Maven repository procedure below.

## JDKs
CI matrix runs **JDK 21 (Temurin)** on Ubuntu/Windows for `build.yml`.
`release.yml` also uses **JDK 21**. JitPack uses
**openjdk21**. Local dev: 21 matches all CI surfaces. Stay on 21 while
`checks/middle` pins Gradle 8.14.x: running Gradle on JDK 25 needs Gradle 9.1+
(Gradle's compatibility matrix), so a newer default splits the lanes across
JDKs. `checks/js-only` runs
Gradle 7.6, which needs **JDK 17** (≤ 19): CI sets it up as step `jdk17`;
Gradle 7.6 predates daemon JVM criteria, so locally `checks/jdk17` finds it.
`useJdkRelease = true` (`-Xjdk-release=1.8`) makes JDK 9+ API calls a compile
error; bytecode target is `javaLangTarget=1.8` (aligned with BCV). Kotlin
stdlib calls newer than Gradle 7.6's embedded 1.7.10 have NO compile-time
guard (the stdlib comes from `gradleApi()`); only `checkKotlinStdlibLinks` in
`checks/js-only` finds them, by looking up every stdlib call in the published
jar, so never assume a stdlib API exists because it compiles.

## Compatibility matrix
Single source of truth: `gradle/libs.versions.toml`. Plugin tested against
the matrix in `README.md`. **Don't widen `kotlinMin`/`bcvMin` casually** —
the reflective compat layer's value is precisely that range. If you bump,
verify **all** smoke modules still build: `checks/js-only` (floor),
`checks/middle` (interior), `checks/latest` (ceiling), `checks/kgp-only`
(embedded-only), and `checks/dual` (coexistence).

**Every dependency tracks its newest stable version by default; only
`kotlinLatest` tracks previews.** CI runs no Gradle preview. A version held
back carries its reason beside the pin and what releases it in `ROADMAP.md`.
Bump everything in one batch, then run `./updateBaseline` once and explain
every baseline diff: Dependabot's PRs miss the Develocity pins in `checks/*`
and cannot refresh API dumps. `checks/*` stay out of `dependabot.yml`:
their catalogs link to the root one, so each bump would open duplicate PRs.

**Never break these for consumers:** a committed `.d.ts` baseline is never
deleted or silently moved; the published coordinate, plugin id and
`trigger=` line format stay; `java-diff-utils` stays the only runtime
dependency; README, CHANGELOG and the Plugin Portal compatibility flags
(`compatibility { features { } }` in `fluxo-bcv-js/build.gradle.kts`) claim, yes
OR no, only what a lane tests. Reading the code is no test: the Portal showed
"Isolated Projects ✗" for versions that support them, and a published version's
listing cannot be corrected without a new release.

1.1.0 added the dual-mode contract: the plugin activates on EITHER the
external BCV plugin (1.0.x behaviour) OR KGP-embedded `abiValidation { }`
(Kotlin 2.2+). External BCV is in **maintenance mode** upstream (bug-fix
releases only); new ABI features land in KGP-embedded validation.

**Bumping build-side `kotlin` (the published-JAR compiler) is
consumer-invisible — but FALSIFY across four independent channels, never
just one.** The published POM **and** Gradle `.module` exclude
`kotlin-stdlib*`/`kotlin-metadata` (Gradle supplies the Kotlin runtime to
plugin consumers), so `java-diff-utils` is the *only* declared runtime dep
and the compiler version cannot leak downstream. Before concluding
"tooling-only, no release" on a `kotlin` bump, diff all four against the
pre-bump revision: (1) `:plugin:apiCheck` (JVM ABI — signatures only);
(2) `:plugin:generatePomFileForPluginMavenPublication` (POM dep contract);
(3) `:plugin:generateMetadataFileForPluginMavenPublication` (`.module` —
the *primary* contract for Gradle consumers; the POM defers to it); and
(4) the emitted **bytecode major version** (must stay `52`/Java 8 — the
basis of the Gradle-7.6+/old-runtime compat claim; `:plugin:classes`
fails on any other major, so a green build covers it). `apiCheck` alone is insufficient:
it sees neither the POM/metadata dep declarations nor the bytecode target.
A new Kotlin minor can trip a `[fluxo-kmp-conf] … JVM target may be
silently capped … extend the table` warning — benign **only** because we
target the 1.8 floor (capping limits the ceiling, not the floor); verify
channel (4), don't trust the warning's "silently". Pair the bump with
`kotlinLatest`: when the RC it tracked
goes GA, move build-side `kotlin`, `kotlinLangVersion` and
`kotlinApiVersion` onto it **and** advance `kotlinLatest` to the
next preview (or the GA itself if none exists yet) so `checks/latest`
keeps testing the newest available, not a superseded prerelease. Refresh
dependency-guard baselines with `./updateBaseline` (a `kotlin` bump
touches only the root classpath txts).

## CI / branches / release
Workflows in `.github/workflows/`. **Workflow/release/Sigstore specifics,
dependabot+`actions-up` protocol, branch ruleset, build badge + their hard-won
gotchas → `.github/AGENTS.md`** (auto-loads on `.github/` edits). Universal
essentials: default branch = `dev` (NOT `main`; `main` is release-only); flow =
branch `dev` → PR → `/ff`-merge `dev` → release PR `dev`→`main`; Conventional
Commits, flat `--ff-only` (`CONTRIBUTING.md`).

**Before tagging ANY release, test-release it and build every consumer against that artifact.** The matrix uses source or a local test publication. The release jar can differ from both. Publish the release version to a scratch repository (`./gradlew :plugin:publishToMavenLocal -Dmaven.repo.local=<scratch>`, never the real `~/.m2`), then in each consumer on this device (every local checkout whose `gradle/libs.versions.toml` names `fluxo-bcv-js`) pin it, put `mavenLocal()` first in `pluginManagement.repositories`, and run `check` with the same `-Dmaven.repo.local` and `-Dorg.gradle.dependency.verification=lenient`. Revert those lines and delete the scratch afterwards. A defect found after the tag costs another release. **All of this is local, so do it BEFORE asking for the release, never as a step after the yes:** only the push and the tag need the maintainer's word. **Before the version bump, every open plan or roadmap item that changes this library lands in the release or is written down as waiting, with its reason:** a fix known before the tag and left out costs a whole second release.
**Propose a release only for a change its users notice when they build**; a corrected Portal listing alone waits for the next one that has such a change. **Choosing the number: search this file, `README.md` and `ROADMAP.md` for it first**, because a version can already be promised to something.
**fluxo-kmp-conf hard-codes this plugin's version for its own users** (`fluxo-bcv-js` in its catalog): they get a release of this plugin only through a fluxo-kmp-conf release made after it, so when both are due, this one goes first and fluxo-kmp-conf raises its pin.

## Surprises & gotchas (read before debugging)
- **Check file identity at execution.** A cached provider can miss hard links
  created between builds. Keep the cache replay in `checks/dual/sweep`.
- **Test the collector with a matching previous output and the check with no baseline.**
  Logging a collection error and returning lets Gradle reuse stale output.
  Kotlin 2.5 can itself leave stale declarations on the last export's removal.
  Clear only its dedicated generated declarations on execution. An empty
  generator directory means an empty API, a missing input must fail.
  Checking existence during configuration misses a baseline created by a dump
  in the same invocation. Keep both cases in `checks/dual/sweep`, along with
  a JS target containing `wasi` in its name. Only Wasm targets need a WASI check.
- **Gradle path is `:plugin`, not `:fluxo-bcv-js`** (the dir name).
  Subproject was renamed in 1.0.0; `jitpack.yml` and the README JitPack
  snippet were updated in 1.1.0. Watch for new artefacts (Dependabot
  configs, badges) that drift back to the dir-name path.
- **Plugin ID still says "js" not "ts"** despite 1.0.0 internal rename.
  Public contract; don't fix.
- **Build wrapped by `fluxo-kmp-conf`** (`fkcSetupGradlePlugin`). Standard
  `kotlin { jvmToolchain(...) }` won't be where you expect.
- **`afterEvaluate` is required** — KMP target collection isn't ready
  earlier. Code has a `FIXME` to make this lazy; respect it.
- **`./gradlew apiCheck --info` prints the link task the plugin chose for each
  target and its candidates** (`ConfigureTsApiTasks.kt` says why it looks them up
  by name): look there first when a `.d.ts` comes out empty or wrong.
- **Legacy JVM dump** — exclude declarations from the Sync source and preserve
  them at the destination. Exclusion alone lets Sync delete them. Preservation
  alone lets it overwrite them. Require a stale JVM baseline to change while
  conflicting and nested TS baselines survive. A skipped dump passes otherwise.
- **Legacy JVM check** — preserve
  `mustRunAfter(bcvCheckCleaner/bcvBuild/bcvCheck)` or BCV ≤ 0.14's
  `jvmApiCheck` fails with "Expected a single file …" once a `.d.ts` sits
  in `build/api`. A single-file BCV dump needs no TS producer or deletion.
  Keep focused JVM commands independent there. Embedded mode always uses
  `DirConfig.TARGET_DIR` and bypasses cleanup.
- **NEVER put a baseline that a check creates beforehand under `build/`.** Before
  a task's first run Gradle deletes everything in its outputs there, so the file
  vanishes on a fresh checkout and it reads as a plugin defect. Baselines outside
  `build/`, where users keep them, are safe. `--info` prints "Deleting stale output file".
- **Root BCV** — keep `checks/root-bcv` separate so both builds in
  `checks/dual/sweep` can run concurrently without sharing Gradle state.
  Test the child itself. A trigger line
  alone misses absent tasks. Read the local extension or the one BCV binds
  to a JVM or KLIB producer. BCV 0.14 can disable the JVM dump without JVM
  sources and lacks KLIB producers, so keep the legacy root settings path.
  Never infer opt-outs from KLIB task flags or use implicit parent lookup.
- **Dual-mode trigger** (1.1.0+): the pipeline fires on **either**
  external `org.jetbrains.kotlinx.binary-compatibility-validator` OR
  KGP-embedded `kotlin { abiValidation { } }`. Embedded detection reads the
  extension's `enabled` flag first (KGP 2.2/2.3) and only when no readable
  flag exists (KGP 2.4 removed it; its getter throws) checks `tasks.names`
  for `checkKotlinAbi`/`updateKotlinAbi`. Never let the tasks decide while a
  flag exists: KGP 2.3 registers them in every KMP project, and 2.2
  registers `*LegacyAbi` tasks in every one, validation on or off. Reading the
  KGP 2.4.20+ extension itself (e.g. `referenceDumpDir`) needs the
  `kotlin.getAbiValidation()` getter: it is not in the extension container,
  so `extensions.findByName("abiValidation")` returns null. If a future KGP
  renames `checkKotlinAbi`, update `CompatibilityUtils.kt`'s
  `CHECK_KOTLIN_ABI_TASK`/`UPDATE_KOTLIN_ABI_TASK` constants.
- **`safe { }` is narrow** (1.1.0): catches `LinkageError`,
  `ReflectiveOperationException`, `RuntimeException`. VM-fatal errors
  (`OutOfMemoryError`, `StackOverflowError`, `AssertionError`) now
  propagate. Don't widen back to `Throwable`.
- **Lifecycle observable** is part of the integration-test contract:
  `[fluxo-bcv-ts] trigger=external|embedded preferEmbedded=auto|true|false`
  is emitted once whenever configuration runs, so a reused
  configuration-cache entry omits it. Keep the format stable;
  `checks/dual/sweep` greps for it with `--no-configuration-cache`.
- **`FluxoBcvTsExtension` is stable since 1.4.0. NEVER remove or rename a
  property before 2.0, or change what its values or unset default select**: a
  changed default moves committed baselines, as 1.3.0 did. Managed type with
  abstract `Property<T>` getters — Gradle's ManagedFactory synthesizes the impl.
- **Sigstore signing is release-only.** `dev.sigstore.sign` auto-wires
  `sigstoreSign*Publication` into **every** `MavenPublication`'s publish chain —
  incl. `publishToMavenLocal`, so without a gate the canonical local-consumer
  smoke test blocks on a browser-OIDC prompt. fluxo-kmp-conf (0.23+) gates it:
  local, `file:` and snapshot publishes skip it; a release upload or a sign task
  run alone signs. Release-side bundle attach/naming/verification →
  `.github/AGENTS.md`.
- **A CC "cannot serialize DefaultProject / script object" error on a
  third-party task may be OUR lambda.** In `build.gradle.kts`, an `onlyIf`/
  `doLast` that reads `providers`, `project` or any script-level `val`
  captures the script object (and the Project). Capture into a val declared
  INSIDE the configuring block, and retry with that before opting any task
  out of CC with `notCompatibleWithConfigurationCache`.
- **fluxo-kmp-conf (0.16+) owns the whole publication setup; the module's
  `publicationConfig { }` block is what turns it on.** It derives the
  artifactId (`fluxo-bcv-ts`, the plugin name), `project.version` (the
  marker POM reads it), POM url/developer/scm and
  `gradlePlugin.{website,vcsUrl}` from `githubProject` and that block, and the
  POM licence from the root `LICENSE`. Never
  reintroduce manual `version =`/`artifactId`/`pom { }`/`website` wiring: it
  duplicates POM entries. The only override is the POM `<name>`, because
  fluxo-kmp-conf sets it to `projectName`, which also renames the artifact.
  Any non-`file:` publish, `publishPlugins` included, fails without the
  `SIGNING_KEY` PGP key (`release.yml` passes it), and with the key the
  release signs with PGP as well as Sigstore. Signing ignores key expiry, so
  a green release can publish `.asc` files that verifiers report as made by
  an expired key: after a release, verify one downloaded `.asc` against the
  key fetched from keyserver.ubuntu.com, and when it has lapsed extend the
  expiry and re-upload the public key (existing signatures then verify
  cleanly, no re-release). After a fluxo-kmp-conf bump,
  diff the jar's classes (`RELEASE=true ./gradlew :plugin:jar`, then
  `build/libs/plugin-<version>.jar`) and the POM and `.module` in
  `build/checks-repo` against the latest release on the Plugin Portal
  (`curl -L`: it redirects; skip the marker POM, which the Portal rewrites).
  Only a release build strips Kotlin's null-check intrinsics: the
  `checks-repo` jar is a non-release build and differs in most classes
  from the same source. Never use a `git archive` copy of the previous
  revision as the reference either: it also builds a jar with the
  intrinsics kept.
- **fluxo-kmp-conf's `:plugin:checkPluginPortalMetadata` (runs in `check`
  and before `publishPlugins`) fails the build when a field the Plugin Portal
  requires is blank.** Never add a local copy: without that task the gap
  surfaces only in `release.yml`, after the signed tag is pushed.
- **Detekt and Android Lint run only because `fluxo-bcv-js/build.gradle.kts`
  sets `setupVerification = true` and `enableGenericAndroidLint = true`.**
  fluxo-kmp-conf 0.13+ defaults both to false and says nothing, so dropping
  either line makes the `detekt*`/`lint*` tasks vanish. `check` depends on
  `detektMain` and `lint` by name, so it fails ("Task with name … not
  found") instead of staying green; never drop that line to get past the
  error, restore the opt-in. After a fluxo-kmp-conf bump run a real
  `check`: a newer Detekt it selects can reject a key in `detekt.yml`. fluxo-kmp-conf
  runs Detekt 2 here (Kotlin stdlib 2.2+), so `detekt.yml` takes Detekt 2
  keys only. Its type resolution does not get the SAM-with-receiver compiler
  plugin, so `Action` lambdas (`register(…) { dependsOn(…) }`) count as
  "compiler errors during analysis" and type-resolved rules are blind inside
  them; a green `detektMain` does not cover that code. Upstream:
  detekt-core never loads compiler plugins (detekt/detekt#7531); neither
  this build nor fluxo-kmp-conf can fix it.
- **POM metadata audits MUST cover the `gradlePlugin` extension too,
  not just POM XML.** plugin-publish 2.x validates
  `gradlePlugin.{website,vcsUrl}` independently of any POM `<url>` /
  `<scm>`. These are two distinct metadata channels: POM XML feeds
  Maven repositories; `gradlePlugin` feeds the Plugin Portal listing
  page. An audit that only inspects published `.pom` files will miss
  the plugin-publish 2.x gate (which fires at task-execution time, so
  also invisible to `:publishToMavenLocal`).
- **Reflection failures are silently swallowed by `safe { }`.** If
  something silently no-ops on a new Kotlin/BCV, suspect the compat shim
  first.
- **`hasGenerateTypeScriptDefinitions`** flag toggles error message in
  `KotlinTsApiBuildTask`. Don't remove without updating the task.
- **KGP 2.5+ writes `.d.ts` in `<target><Binary>GenerateTypeScriptDefinitions`,
  not the link task** (`dtsGenerationTaskCompat` says why it is found by
  name). Kotlin 2.5 also reorders class members, so a Kotlin 2.5 bump
  rewrites `.d.ts` baselines.
- **wasmWasi is intentionally skipped** (`isTsCompat`). Don't
  enable until Kotlin emits `.d.ts` for it.
- **`updateBaseline` is a shell script, not a Gradle task.** Calling
  `./gradlew apiDump` from root only refreshes the plugin's own dump,
  not the `checks/*` ones. **It must never run `./gradlew --stop`**: that stops
  every Gradle daemon of the version on the machine, killing other builds and
  agent sessions mid-run, and a daemon with stale settings is replaced by
  itself anyway.
- **`DSL_SCOPE_VIOLATION` suppress** in `checks/js-only/build.gradle.kts`
  is for old Gradle <8 catalog access. Keep it.
- **Never commit `checks/*/kotlin-js-store/yarn.lock`** (gitignored). A bare
  `yarn.lock` (no package.json) makes GitHub raise npm Dependabot alerts on
  Kotlin/JS dev-toolchain transitives that are NEVER shipped (plugin runtime
  = java-diff-utils) + aborts security-update runs. The `.d.ts` baselines are
  compiler-derived (npm-toolchain-independent), so pinning protects nothing
  the checks assert. So the KMP cells run no npm at all:
  `checks/no-npm.gradle.kts` switches it off and says why for each switch. A
  cell that gains JS/Wasm tests must stop applying it; if it then needs pinned
  npm versions,
  rename the lock via `YarnRootExtension.lockFileName` (unindexed name).
- ⚠ **Hit something else surprising? Add it here and tell the user.**

## What's NOT in this repo
- No standalone unit suite. Use the consumer builds for integration tests.
  Keep the published examples separate from `checks/all.ts`: the local
  matrix must work before the new version is available remotely.
- No published Dokka site. Source-level KDoc only.
- No release-notes generator; `CHANGELOG.md` is hand-edited, Common
  Changelog *style* with two deliberate house deviations — do NOT
  "correct" them: (1) a recurring `### Updated` category for version/
  dependency bumps (not a canonical Common Changelog category);
  (2) released entries are treated as IMMUTABLE history — fix a
  released entry only to correct a factual error (as `1e264ab` did
  for the Sigstore bullet), never to re-categorise/re-order. A
  consumer-invisible change (CI/infra/tooling/build-compiler bump
  proven across the 4 channels above) gets NO entry and leaves
  `## Unreleased` empty — that emptiness is correct, not an omission;
  the changelog is a *consumer* document.

## External pointers
- BCV upstream: https://github.com/Kotlin/binary-compatibility-validator
- Originating issue: Kotlin/binary-compatibility-validator#42
- `fluxo-kmp-conf`: https://github.com/fluxo-kt/fluxo-kmp-conf
- Common Changelog: https://common-changelog.org/
