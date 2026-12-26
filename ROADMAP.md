# Roadmap, ideas, and notes

<details>
  <summary>Show</summary>

Keep one validator and one baseline location per module. Preserve existing
baselines and the Java DSL. Publication and downstream adoption are separate decisions.

## Local checks

- Charge setup to each lane and reject slow passes. Keep CI hang limits separate.
  Edits: `checks/all.ts`, `.github/workflows/build.yml`.
- Share one fresh publication among independent consumers. Keep source builds
  serialized where outputs overlap. Preserve each failure assertion, cache replay
  and direct baseline refresh. Edits: `checks/{dual,isolated}/sweep`,
  `checks/dual/*.gradle.kts`, `checks/publish`, `checks/all.ts`, `.github/workflows/build.yml`.

## Release dependencies

- Release this plugin before updating the pin in fluxo-kmp-conf. Its users
  receive the new plugin only with a subsequent fluxo-kmp-conf release.
- When fluxo-io adopts a release with empty JS dumps, remove its `tsApiBuild`
  bridge in `fluxo-io-rad/build.gradle.kts` and check its empty baseline from
  a clean build. Keep the bridge while the consumer still uses 1.3.3.
- Remove `@Incubating` from `FluxoBcvTsExtension` in 1.4.0. 1.2.0 and 1.3.0
  each changed what `preferEmbedded` does, and the promise waits for a
  release that does not; another such change moves it again.

## Conditional ideas

- Pull requests for
  - https://github.com/square/wire
  - https://github.com/DrewCarlson/mobius.kt
  - https://github.com/Liftric/cognito-idp
  - https://github.com/search?q=binaries.executable+path%3A*.kts&type=code&ref=opensearch
- Idea, blocked: check the dumped Wasm-JS declarations against the linked
  binary. The plugin trusts the `.d.ts` the compiler emits, so a compiler
  bug that drops or mistypes an export passes `apiCheck`.
  [wasmshake](https://github.com/sudo-kw/wasmshake)'s `dts` command derives
  declarations from the `.wasm` export section instead, an independent second
  source. Limits: a binary knows only raw value types (`i32`, `externref`), so
  it can confirm that an export exists and its arity, never its TypeScript
  type; and Kotlin's JS glue may rename exports. Recheck WasmGC support
  before trying it (`4941b31` lacks it). Scope is a
  stop-gap plugin: take this up only if a real compiler defect slips through.
  Evidence: Vault `02-library/01-oss/dev-and-build-tooling/wasmshake.md`.
- JAR shrinking via ProGuard/R8 — prototype archived as tag
  `archive/feat-shrinking` (`git switch -c feat/shrinking
  archive/feat-shrinking` to resume). Deferred: a plugin JAR is
  build-time-only (never shipped into consumer apps), so size is
  near-irrelevant; the ~1k-line `.pro` ruleset isn't worth the upkeep.
  Revisit only if the JAR grows materially.

</details>
