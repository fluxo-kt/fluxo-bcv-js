# Roadmap, ideas, and notes

<details>
  <summary>Show</summary>

Highest consequence first.

- After the next fluxo-kmp-conf release whose tag contains
  `.github/actions/published-state`: delete `actions-up-ignore` from that
  `uses:` line in `.github/workflows/release.yml` and run `actions-up` to pin
  the release (v0.23.1 predates the action, so actions-up would pin a tag
  without it).

- Kotlin 2.5.0 removed `kotlinLangVersion = 2.0` ("Language version 2.0 is
  no longer supported; use version 2.2 or greater"), so build-side `kotlin`
  is held on 2.4.21 while `kotlinLatest` tracks 2.5. Raising the language
  version breaks the Gradle 7.6 floor (reason in
  `gradle/libs.versions.toml`), so moving the compiler to 2.5+ needs one of:
  raise the Gradle
  floor (needs a ruling; first find the lowest Gradle whose embedded Kotlin
  reads the new module file), or ship the jar without
  `META-INF/*.kotlin_module` (only internal top-level functions need it;
  unproven).
- When a Kotlin 2.6 preview appears: move `kotlinLatest` onto it and run
  `./updateBaseline` (Dependabot's bump PR cannot refresh baselines;
  procedure in AGENTS.md "Compatibility matrix"). Build-side `kotlin` moves
  only once the item above is resolved; before it does, check that CodeQL's
  bundled Kotlin ceiling covers that version: CodeQL builds the plugin at
  build-side Kotlin.
- Remove `@Incubating` from `FluxoBcvTsExtension` in 1.4.0. 1.2.0 and 1.3.0
  each changed what `preferEmbedded` does, and the promise waits for a
  release that does not; another such change moves it again.
- AGP Kotlin Multiplatform Android target lane: a single BCV-platform target
  without BCV tasks must not fail configuration (`androidApiBuild` not
  found). Covered only by code today; a lane costs an Android SDK in CI.
- Support BCV applied only to the root project (BCV's documented layout):
  today the plugin sees BCV only where it is applied, so such subprojects get
  embedded mode or nothing. Supporting it means detecting BCV through the
  ancestors' extension and extending the BCV < 0.15 refusal there too (that
  BCV's root-configured `apiDump` would still delete per-target baselines);
  needs a multi-project cell.
- Integration tests — incl. resolving the *published* plugin end-to-end
  from the Plugin Portal (`plugins{}`) and JitPack (`useModule`).
  `checks/js-only` resolves the published marker + jar from a local repo,
  but no lane hits either real repository, so a wrong coordinate in the
  README or the published metadata ships undetected
- Pull requests for
  - ★4000 https://github.com/square/wire
  - ★49 https://github.com/DrewCarlson/mobius.kt
  - ★23 https://github.com/Liftric/cognito-idp
  - https://github.com/search?q=binaries.executable+path%3A*.kts&type=code&ref=opensearch
- Idea, blocked: check the dumped Wasm-JS declarations against the linked
  binary. The plugin trusts the `.d.ts` the compiler emits, so a compiler
  bug that drops or mistypes an export passes `apiCheck`.
  [wasmshake](https://github.com/sudo-kw/wasmshake)'s `dts` command derives
  declarations from the `.wasm` export section instead, an independent second
  source. Limits: a binary knows only raw value types (`i32`, `externref`), so
  it can confirm that an export exists and its arity, never its TypeScript
  type; and Kotlin's JS glue may rename exports. It also cannot read
  Kotlin/Wasm output today (no WasmGC support at `4941b31`). Scope is a
  stop-gap plugin: take this up only if a real compiler defect slips through.
  Evidence: Vault `02-library/01-oss/dev-and-build-tooling/wasmshake.md`.
- JAR shrinking via ProGuard/R8 — prototype archived as tag
  `archive/feat-shrinking` (`git switch -c feat/shrinking
  archive/feat-shrinking` to resume). Deferred: a plugin JAR is
  build-time-only (never shipped into consumer apps), so size is
  near-irrelevant; the ~1k-line `.pro` ruleset isn't worth the upkeep.
  Revisit only if the JAR grows materially.

</details>
