# Roadmap, ideas, and notes

<details>
  <summary>Show</summary>

Highest consequence first.

- **Dump an empty API as an empty file on Kotlin 2.5.** KGP 2.5.0 writes no declarations for a target that
  exports nothing (2.4 wrote a two-line prelude), so `tsApiCheck` fails on every clean build of such a module;
  fluxo-io carries a bridge for it in `fluxo-io-rad/build.gradle.kts`. When the dedicated generation task ran and
  produced no file, the API is empty: write an empty dump. Fail only when no task produces declarations at all.
  KGP's task is cacheable but never clears its folder, so removing the last export keeps the old file, which the
  build cache then stores for the clean inputs. Needs a cell without exports, run from a clean folder.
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
  needs a multi-project cell. A module can detect it without looking at another
  project: root-applied BCV creates its `apiCheck` task in each Kotlin module. Read
  the ancestor's extension only then, which costs Isolated Projects nothing,
  because BCV 0.18.2 applied to the root already fails there without this
  plugin. Cost to users: such builds pass today with an error message and
  would fail after an upgrade until `apiDump` creates their baselines.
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
