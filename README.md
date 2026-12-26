# Fluxo-BCV-TS
## Binary Compatibility Validator for Kotlin/TypeScript definitions (JS, WASM targets)

[![Gradle Plugin Portal][badge-plugin]][plugin]
[![JitPack][badge-jitpack]][jitpack]
[![Build](https://img.shields.io/github/check-runs/fluxo-kt/fluxo-bcv-js/dev?nameFilter=Build%20and%20check%20on%20ubuntu&label=Build)](../../actions/workflows/build.yml)
[![Common Changelog](https://common-changelog.org/badge.svg)](CHANGELOG.md)

[![KotlinX BCV Compatibility](http://img.shields.io/badge/KotlinX%20BCV-0.8%20--%200.18.2-7F52FF?logo=kotlin&logoWidth=10&logoColor=7F52FF&labelColor=2B2B2B)][bcv]
[![Kotlin Compatibility](http://img.shields.io/badge/Kotlin-1.7.22+-7F52FF?logo=kotlin&logoWidth=10&logoColor=7F52FF&labelColor=2B2B2B)](https://github.com/JetBrains/Kotlin)
[![Gradle Compatibility](http://img.shields.io/badge/Gradle-7.6+-f68244?logo=gradle&labelColor=2B2B2B)](https://gradle.org/releases/)

A tiny Gradle plugin that adds TypeScript (JS) API support to the
KotlinX [Binary Compatibility Validator][bcv] (BCV).

Use it with **Kotlin/JS IR** or **Kotlin/Wasm-JS** in [Kotlin Multiplatform][KMM]
or with the standalone [Kotlin/JS][KJS] plugin. WASI emits no TypeScript declarations.

It runs alongside KLIB validation using the same BCV tasks.

Run `apiDump` to create the TypeScript baselines and commit them. Run `apiCheck`
or `check` in CI. Review the diff before running `apiDump` again.

The check compares the compiler's generated declarations with the committed text.
Keep both files in UTF-8. If decoding fails, regenerate the compiler output or
restore the baseline from version control before reviewing the diff.
Even compatible additions or reordered members can produce a diff. A match does
not prove runtime compatibility or check the contents of a repackaged npm archive.
The plugin fills this gap until Kotlin's validator covers generated TypeScript declarations.

Initially [was made][fluxo-bcv-commit] for the [Fluxo][fluxo] state management framework,
but then published for general use.


### Compatibility

Kotlin has supported generation of TypeScript declarations [since 1.6.20](https://kotlinlang.org/docs/whatsnew1620.html#improvements-to-export-and-typescript-declaration-generation).
Compatibility tested with:

|  Version   |       BCV[^1]        | Kotlin  | Gradle |
|:----------:|:--------------------:|:-------:|:------:|
|  1.4.0[^2] | 0.8 - 0.18.2 (tested 0.8.0, 0.16.3, 0.18.2) OR KGP-embedded[^3] | 1.7.22+ (tested 1.7.22, 2.2.21, 2.5.0, 2.5.20-Beta1) | 7.6+ (tested 7.6.6, 8.14.9, 9.9.4) |
|  1.3.3[^2] | 0.8 - 0.18.2 (tested 0.8.0, 0.16.3, 0.18.2) OR KGP-embedded[^3] | 1.7.22+ (tested 1.7.22, 2.2.21, 2.5.0, 2.5.20-Beta1) | 7.6+ (tested 7.6.6, 8.14.9, 9.9.4) |
|  1.3.2[^2] | 0.8 - 0.18.2 (tested 0.8.0, 0.16.3, 0.18.2) OR KGP-embedded[^3] | 1.7.22+ (tested 1.7.22, 2.2.21, 2.5.0, 2.5.20-Beta1) | 7.6+ (tested 7.6.6, 8.14.9, 9.9.4) |
|  1.3.1[^2] | 0.8 - 0.18.2 (tested 0.8.0, 0.16.3, 0.18.2) OR KGP-embedded[^3] | 1.7.22+ (tested 1.7.22, 2.2.21, 2.4.21, 2.5.0-RC2) | 7.6+[^4] (tested 7.6.6, 8.14.5, 9.9.3) |
|  1.3.0[^2] | 0.8 - 0.18.2 (tested 0.8.0, 0.16.3, 0.18.2) OR KGP-embedded[^3] | 1.7.22+ (tested 1.7.22, 2.2.21, 2.4.20, 2.5.0-Beta1) | 7.6+[^4] (tested 7.6.6, 8.14.5, 9.8.0) |
|  1.2.0[^2] | 0.8 - 0.18.2 (tested 0.8.0, 0.16.3, 0.18.2) OR KGP-embedded[^3] | 1.7.22+ (tested 1.7.22, 2.2.21, 2.4.20, 2.5.0-Beta1) | 7.6+[^4] (tested 7.6.6, 8.14.5, 9.8.0) |
|  1.1.0[^2] | 0.8 - 0.18.1 OR KGP-embedded[^3] | 1.7.22+ |  7.6+  |
|   1.0.0    |      0.8 - 0.15      | 1.7.22+ |  7.6+  |
|   0.3.0    |      0.8 - 0.14      | 1.6.20+ |  7.6+  |
|   0.2.0    |      0.8 - 0.13      | 1.6.20+ |  7.4+  |

[^1]: "BCV" denotes the ABI-validation source — until 1.0.x only the external [KotlinX Binary Compatibility Validator][bcv]; in 1.1.0 also KGP-embedded `abiValidation { }` (Kotlin 2.2+).
[^2]: External KotlinX BCV is [in maintenance mode](https://github.com/Kotlin/binary-compatibility-validator#readme): bug-fix releases only; new features go to KGP-embedded `abiValidation`.
[^3]: KGP-embedded `abiValidation { }` activates the embedded mode without applying the external BCV plugin. Requires Kotlin 2.2+ and the consumer-side `@OptIn(ExperimentalAbiValidation::class)` ceremony; the full pipeline is tested on 2.5.0 and 2.5.20-Beta1, embedded detection and baseline location also on 2.2.21, detection on 2.3.21. See [Dual-mode usage](#dual-mode-usage-110) below.
[^4]: Up to 1.3.1, configure `fluxoBcvTs { }` from build scripts there. On Gradle older than 8.3 (embedded Kotlin before 1.9; reproduced on 7.6.6), a `kotlin-dsl` convention plugin (buildSrc or an included build) that references `FluxoBcvTsExtension` fails to compile against the plugin's Kotlin metadata 2.0 unless it adds `-Xskip-metadata-version-check`.


### How to use

[![Gradle Plugin Portal][badge-plugin]][plugin]

Apply both plugins in each module you check. Applying BCV twice, in the root
and in a module, fails the build.

**BCV applied to the root project** works since 1.4.0. Leave it there and apply Fluxo in each
[child module](checks/root-bcv/child/build.gradle.kts). Fluxo follows BCV's dump
directory and opt-outs even when KLIB validation is off. For BCV before 0.15,
apply Fluxo at the [root](checks/root-bcv/build.gradle.kts) too so JS-only
children receive those settings without a JVM task. Review the first
`:child:apiDump` before committing new baselines. For Isolated Projects,
keep both plugins local to the module or use embedded validation.

```kotlin
// in the `build.gradle.kts` of the target module.
plugins {
  kotlin("multiplatform") version "2.4.21" // <-- any Kotlin 1.7.22+ (see Compatibility above)
  id("org.jetbrains.kotlinx.binary-compatibility-validator") version "0.18.2" // <-- 0.8 .. 0.18.2
  id("io.github.fluxo-kt.binary-compatibility-validator-js") version "1.4.0" // <-- add here
}
kotlin {
  js {
    binaries.executable() // or binaries.library(); one is needed for TS definitions
    nodejs() // or browser()
  }
}
```

<details>
<summary>How to use snapshots from JitPack repository</summary>

[![JitPack][badge-jitpack]][jitpack]

```kotlin
// in the `build.gradle.kts` of the target module.
plugins {
  kotlin("multiplatform") version "2.4.21" // <-- any Kotlin 1.7.22+ (see Compatibility above)
  id("org.jetbrains.kotlinx.binary-compatibility-validator") version "0.18.2" // <-- 0.8 .. 0.18.2
  id("io.github.fluxo-kt.binary-compatibility-validator-js") // <-- add here, no version needed for jitpack usage
}
kotlin {
  js {
    binaries.executable() // or binaries.library(); one is needed for TS definitions
    nodejs() // or browser()
  }
}
```
```kotlin
// in the `settings.gradle.kts` of the project
pluginManagement {
  repositories {
    gradlePluginPortal()
    maven("https://jitpack.io") // <-- add jitpack repo
  }
  resolutionStrategy.eachPlugin {
    if (requested.id.toString() == "io.github.fluxo-kt.binary-compatibility-validator-js")
      useModule("com.github.fluxo-kt.fluxo-bcv-js:fluxo-bcv-ts:v1.4.0") // <-- specify a release tag or a commit.
  }
}
```
</details>

Module examples for:
- [Latest setup](checks/latest/build.gradle.kts)
- [Oldest setup](checks/js-only/build.gradle.kts)
- [Embedded-only setup](checks/kgp-only/build.gradle.kts) (KGP `abiValidation`, no external BCV)
- [Dual-mode setup](checks/dual/build.gradle.kts) (both validators active)


### Dual-mode usage (1.1.0+)

The external [KotlinX BCV][bcv] plugin is [in maintenance mode](https://github.com/Kotlin/binary-compatibility-validator#readme). To survive the transition to KGP-embedded `abiValidation { }`, the plugin now activates on **either** trigger source:

- **external mode** — the external `org.jetbrains.kotlinx.binary-compatibility-validator` plugin is applied (the 1.0.x behaviour).
- **embedded mode** — KGP-native `kotlin { abiValidation { } }` is configured (Kotlin 2.2+, opt-in via `@OptIn(ExperimentalAbiValidation::class)`).

When **both** are present, embedded mode drives by default (since 1.3.0; external before), because external BCV only gets bug fixes now. `preferEmbedded = false` in the `fluxoBcvTs` extension keeps external mode.

The selected mode decides where `.d.ts` baselines live and which opt-outs apply:

- **external** — BCV's `apiDumpDirectory` and layout (`api/` unless there are several JVM/Android targets, then per target), and BCV's `ignoredProjects` / `validationDisabled`.
- **embedded** — KGP's `abiValidation { referenceDumpDir }` (default `api/`), always per target (`api/ts/`, `api/wasmTs/`); BCV's opt-outs do not apply.

Switching to embedded mode changes where checks look for baselines. This also
happens when upgrading to 1.3.0 with both validators active. Review the files
from `./gradlew apiDump` before retiring old baselines. External BCV versions
before 0.15 use directory sync. Fluxo keeps the external layout with a warning
to avoid moving existing baselines. In the shared directory, only the TypeScript
dump updates declarations. A focused `jvmApiDump` leaves them alone.

```kotlin
// in the `build.gradle.kts` of the target module.
plugins {
  kotlin("multiplatform") version "2.4.21"
  id("io.github.fluxo-kt.binary-compatibility-validator-js") version "1.4.0"
  // NOTE: NO `org.jetbrains.kotlinx.binary-compatibility-validator` —
  // embedded mode replaces the external plugin entirely.
}

@OptIn(org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation::class)
kotlin {
  abiValidation { } // activates KGP-embedded validation
  js {
    binaries.executable()
    nodejs()
  }
  // … other targets …
}

// Optional. The regular check task already includes TypeScript validation.
fluxoBcvTs {
  // wireToKgpAbi.set(true)   // run all of apiCheck, including active BCV checks, from checkKotlinAbi
  // preferEmbedded.set(false) // only when both validators are present, to keep BCV's layout
}
```

The plugin emits a single machine-parseable lifecycle line whenever configuration runs (none when Gradle reuses a configuration-cache entry), indicating the resolved path:

```
[fluxo-bcv-ts] trigger=external|embedded preferEmbedded=auto|true|false
```

The `fluxoBcvTs` extension is stable since 1.4.0: until 2.0 no release removes or renames its properties, or changes what their values and unset defaults select. The KGP-side `abiValidation` extension is itself `@OptIn(ExperimentalAbiValidation::class)` — that ceremony is consumer-side and is independent of `fluxoBcvTs`.


### Versioning

Uses [SemVer](http://semver.org/) for versioning.


### License

[![License: MITNC-1.1](https://img.shields.io/badge/License-MITNC--1.1-red.svg)](LICENSE)

Open source under [MITNC 1.1](LICENSE), the [MIT + No Capture](https://github.com/the-shop/mitnc) license, in every version after 1.3.2. Use, change, ship and sell the plugin freely, unless you are an AI lab that section 2(a) of the license excludes. Checking your library with the plugin puts no license terms on your library, and you can still show the plugin's code to an AI service for your own work.

Code adapted from [BCV][bcv] stays under the [Apache License 2.0](NOTICE), as do all versions up to 1.3.2.


[bcv]: https://github.com/Kotlin/binary-compatibility-validator

[KMM]: https://kotlinlang.org/docs/multiplatform-get-started.html
[KJS]: https://kotlinlang.org/docs/js-project-setup.html

[plugin]: https://plugins.gradle.org/plugin/io.github.fluxo-kt.binary-compatibility-validator-js
[badge-plugin]: https://img.shields.io/gradle-plugin-portal/v/io.github.fluxo-kt.binary-compatibility-validator-js?label=Gradle%20Plugin&logo=gradle

[jitpack]: https://www.jitpack.io/#fluxo-kt/fluxo-bcv-js
[badge-jitpack]: https://www.jitpack.io/v/fluxo-kt/fluxo-bcv-js.svg

[fluxo]: https://github.com/fluxo-kt/fluxo
[fluxo-bcv-commit]: https://github.com/fluxo-kt/fluxo/commit/252e5d859078ea28e5bf496067424b0b5b5c8f73
