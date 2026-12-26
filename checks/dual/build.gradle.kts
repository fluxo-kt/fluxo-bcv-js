// Dual-mode coexistence smoke: BOTH external KotlinX BCV AND
// KGP-embedded `abiValidation` are active. This is the migration-
// window cell — what a 1.0.x user looks like the day they enable
// embedded validation without removing the external plugin.
//
// Exercises the path-selection contract by reading
// `-PpreferEmbedded={true|false|auto}` from the command line and
// forwarding it into `fluxoBcvTs { preferEmbedded.set(...) }`. `sweep`
// runs apiCheck once per preference and asserts the lifecycle line and
// the baseline dir: `api/` (external, BCV's COMMON layout) or
// `api/ts/` + `api/wasmTs/` (embedded, per-target). Both sets hold
// byte-identical baselines; only their location differs.

// Newest STABLE Kotlin (`kotlin`, the build-side version): latest/kgp-only
// already cover the preview, so this keeps a consumer cell on the release
// most users actually run.
plugins {
    kotlin("multiplatform") version libs.versions.kotlin
    id("org.jetbrains.kotlinx.binary-compatibility-validator") version libs.versions.bcvLatest
    id("io.github.fluxo-kt.binary-compatibility-validator-js") version libs.versions.fluxoBcvJs
}

// On Kotlin 2.4+ an empty `abiValidation { }` block switches validation on
// (2.4 removed `.enabled`); KGP then creates `:checkKotlinAbi`, which is what
// the plugin's embedded detection sees. Kotlin 2.2/2.3 need the `enabled` flag,
// set only by the sweep's Kotlin 2.3 run (`-PabiEnabledFlag`); on 2.4+ its
// getter throws. `-PexternalOnly` leaves the block out, so the sweep can prove a
// project without it is not mistaken for embedded (which would move its baselines).
val abiEnabledFlag = hasProperty("abiEnabledFlag")
val freshBaselines = providers.gradleProperty("freshBaselines").orNull?.let { file(it) }
val jsTarget = if (hasProperty("customTarget")) "wasInJs" else "js"
val noExports = hasProperty("noExports")
if (freshBaselines != null && jsTarget != "js") {
    // Hard links require the same filesystem. Keep the clean replay separate
    // from the incremental build that removes the last export.
    val dir = if (hasProperty("freshOutputs")) "build" else "incremental"
    layout.buildDirectory.set(freshBaselines.resolve(dir))
}

@OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
kotlin {
    if (!hasProperty("externalOnly")) {
        @OptIn(org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation::class)
        abiValidation {
            if (freshBaselines != null) {
                // This script also compiles on 2.3, before the top-level getter existed.
                val dir = javaClass.getMethod("getReferenceDumpDir").invoke(this)
                (dir as DirectoryProperty).set(freshBaselines)
            }
            if (abiEnabledFlag) {
                @Suppress("DEPRECATION_ERROR")
                enabled.set(true)
            }
        }
    }

    jvm()
    if (project.hasProperty("drift")) {
        sourceSets.getByName("commonMain").kotlin.srcDir("drift")
    }
    if (noExports) {
        // Keep the compilation and binary real. NO-SOURCE would skip the generator.
        sourceSets.getByName("commonMain").kotlin.setSrcDirs(listOf("noExports"))
    }
    js(jsTarget) {
        nodejs()
        browser()
        if (jsTarget != "js") useEsModules()
        binaries.executable()
    }
    wasmJs {
        nodejs()
        browser()
        binaries.executable()
    }
}

if (noExports) {
    // Restoring an empty directory from cache would erase stale declarations
    // without exercising cleanup. Compilation and linking can still be reused.
    afterEvaluate {
        tasks.named("${jsTarget}ProductionExecutableGenerateTypeScriptDefinitions") {
            outputs.doNotCacheIf("Exercise last-export removal") { true }
        }
    }
}

// Path-selection knob — defaults to AUTO (Property unset = null = AUTO
// branch in the trigger). CI overrides via `-PpreferEmbedded=true|false`
// to exercise the explicit branches.
// Embedded mode must ignore BCV's opt-outs. BCV is switched off exactly when
// embedded mode is asked for, so the `.d.ts` tasks vanish (and the sweep
// fails) if the plugin still obeyed BCV there.
apiValidation {
    validationDisabled = project.findProperty("preferEmbedded")?.toString() == "true"
}

fluxoBcvTs {
    if (project.hasProperty("wireAbi")) wireToKgpAbi.set(true)
    when (project.findProperty("preferEmbedded")?.toString()) {
        "true" -> preferEmbedded.set(true)
        "false" -> preferEmbedded.set(false)
        // null / "auto" / "" → leave unset (AUTO).
        else -> { }
    }
}

// Keep the real producers and change only what reaches the two collectors. A stale
// JS dump or a matching first Wasm file can otherwise make a broken build pass.
if (hasProperty("brokenDefinitions")) {
    afterEvaluate {
        tasks.named("tsApiBuild") {
            (property("generatedDefinitions") as ConfigurableFileCollection).setFrom(emptyList<File>())
        }
        tasks.named("wasmTsApiBuild") {
            (property("generatedDefinitions") as ConfigurableFileCollection)
                .from("api/wasmTs/check-dual.wasmJs.d.ts")
        }
    }
}

// Let apiCheck supply its own dependencies so a missing edge stays visible.
providers.gradleProperty("expectedJsDir").orNull?.let { jsDir ->
    val wasmDir = providers.gradleProperty("expectedWasmDir").get()
    extra["expectedBaselines"] = mapOf(
        "ts" to file("$jsDir/$name.js.d.ts"),
        "wasmTs" to file("$wasmDir/$name.wasmJs.d.ts"),
    )
    apply(from = "../baselines.gradle.kts")
}

apply(from = "../no-npm.gradle.kts")
