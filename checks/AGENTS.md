# AGENTS.md — the check cells

Consumer builds that test the plugin across the versions it supports. Paths are
from the repository root.

## Running a cell
Every cell but `js-only` runs its Gradle daemon on **JDK 21** whatever the
shell's JDK, because `gradle/gradle-daemon-jvm.properties` (linked from
`checks/middle`) sets it: never delete it or raise it past 21. On a newer JDK
the matrix cells fail with errors that look like plugin defects (an older
Kotlin cannot parse the JDK's version string, BCV cannot read the class
files). `js-only` needs 17, see **JDKs** in the root guide.

Running one cell by hand? Take its command from `build.yml`, with ITS OWN wrapper
(root `./gradlew -p checks/<cell>` runs ROOT's Gradle on it). `checks/dual` and
`checks/isolated` pass or fail only through their `sweep`: `check` in `dual` fails on a
klib.api baseline the cell deliberately does not commit, and a plain run of
`isolated` passes on a violation.

## Cells
- `checks/latest/` — composite-build smoke, newest Kotlin+BCV, KMP
  (`jvm + js + wasmJs + wasmWasi`; no native target, see its build script), root's Gradle.
- `checks/middle/` — matrix interior (`kotlinMiddle` + `bcvMiddle`, its own
  Gradle wrapper). Catches drift between floor and ceiling. Its CI lane adds
  two rows (build script explains): `-PbcvVersion=0.14.0` tests JVM dump isolation
  and the shared-directory cleaner on a BCV that needs it, and `-PembeddedRow` tests
  KGP 2.2/2.3 embedded mode's `legacyDump.referenceDumpDir`.
- `checks/kgp-only/` — embedded-only path: KGP `abiValidation { }`,
  NO external BCV. Validates dual-mode trigger + the per-target layout.
- `checks/dual/` — both validators active; `checks/dual/sweep` (CI's dual
  lane) runs `-PpreferEmbedded={auto,true,false}` and asserts the lifecycle
  line plus the baseline layout (`api/` external, `api/ts/` embedded). It also
  changes source exports to force JVM and TS diffs. External BCV without
  `abiValidation { }` (`-PexternalOnly`) must stay external, because the both-active
  default would otherwise move its baselines. Keep new contract checks in the sweep.
- `checks/root-bcv/` — BCV applied only to the root project, run by the same
  sweep beside `dual`. It also takes the configuration-only rows for setups no cell
  builds, BCV 0.14 (`-PbcvVersion`) and Kotlin 2.3 (`-PkotlinVersion`), via
  overrides in the `settings.gradle.kts` it shares with `dual`.
- `checks/js-only/` — floor smoke (`bcvMin`, `kotlinMin`, legacy
  `kotlin("js")` plugin, the Gradle 7.6.x floor on JDK 17). Gradle 7.6 cannot
  build the plugin (KGP 2.x, plugin-publish 2.x), so this cell resolves the
  PUBLISHED plugin from `fluxo-bcv-js/build/checks-repo`: run
  `./gradlew :plugin:publishAllPublicationsToChecksRepository` first, or it
  tests a stale jar.
- `checks/isolated/` — Gradle Isolated Projects, configuration only, through its
  `sweep`; runs at the end of CI's `js-only` lane. It backs the Portal's `isolatedProjects` flag. When red, first check whether the violation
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

## Rules for tests here
- **Test the collector with a matching previous output and the check with no baseline.**
  Logging a collection error and returning lets Gradle reuse stale output.
  Kotlin 2.5 can itself leave stale declarations on the last export's removal.
  Clear only its dedicated generated declarations on execution. An empty
  generator directory means an empty API, a missing input must fail.
  Checking existence during configuration misses a baseline created by a dump
  in the same invocation. Keep both cases in `checks/dual/sweep`, along with
  a JS target containing `wasi` in its name. Only Wasm targets need a WASI check.
- **NEVER put a baseline that a check creates beforehand under `build/`.** Before
  a task's first run Gradle deletes everything in its outputs there, so the file
  vanishes on a fresh checkout and it reads as a plugin defect. Baselines outside
  `build/`, where users keep them, are safe. `--info` prints "Deleting stale output file".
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
