import groovy.json.JsonSlurper

plugins {
    kotlin("multiplatform") version libs.versions.kotlinLatest
    id("org.jetbrains.kotlinx.binary-compatibility-validator") version libs.versions.bcvLatest
    id("io.github.fluxo-kt.binary-compatibility-validator-js")
}

// `ExperimentalWasmDsl` moved package between Kotlin versions:
// pre-2.4: `org.jetbrains.kotlin.gradle.targets.js.dsl`
// 2.4+:    `org.jetbrains.kotlin.gradle`
// The new location subsumes the old via type alias in some 2.x lines,
// but Kotlin 2.4-RC requires the canonical 2.4 path.
@OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
kotlin {
    jvm()
    // No native target: the plugin skips non-JS/Wasm targets (jvm and wasmWasi cover
    // that), and BCV's KLIB dump already spans js/wasmJs/wasmWasi. A native target only
    // made every CI run download the Kotlin/Native toolchain (~/.konan is not cached),
    // most slowly on Windows.
    // The build script enables TS generation itself, as real consumers do
    // (e.g. fluxo). KGP's `generateTypeScriptDefinitions()` is not idempotent,
    // so this cell covers the plugin's second call on an already-enabled target.
    // Library + executable together: the plugin must link only the library.
    js {
        nodejs()
        browser()
        binaries.library()
        binaries.executable()
        generateTypeScriptDefinitions()
    }
    wasmJs {
        nodejs()
        browser()
        binaries.library()
        binaries.executable()
        generateTypeScriptDefinitions()
    }
    wasmWasi {
        nodejs()
        binaries.executable()
    }
}

// Develocity 4.x: `buildScan` lives under `develocity { }`,
// `termsOfService*` renamed `termsOfUse*` (lazy `Property<String>`
// — must use `.set(...)`, not direct assignment). Terms are accepted
// unconditionally so the plugin doesn't complain on every build.
// `publishing.onlyIf { false }` restores the Gradle Enterprise 3.x
// opt-in behaviour: scans publish only when explicitly requested via
// `--scan` or the `buildScanPublishPrevious` task. Without this gate,
// Develocity 4.x auto-publishes on EVERY build — leaking task graphs,
// timings, and dependency info to public scan URLs.
develocity {
    buildScan {
        termsOfUseUrl.set("https://gradle.com/help/legal-terms-of-use")
        termsOfUseAgree.set("yes")
        publishing.onlyIf { false }
    }
}

apiValidation {
    @OptIn(kotlinx.validation.ExperimentalBCVApi::class)
    klib {
        enabled = true
    }
}

// A green `check` must mean the `.d.ts` baselines were compared: name the plugin's
// tasks explicitly so a silently skipped target fails task-graph resolution
// ("Task with path '…' not found") instead of passing on nothing.
tasks.named("check") { dependsOn("tsApiCheck", "wasmTsApiCheck") }

// Follow the package's own types entry. A correct compiler dump alone cannot
// catch KGP staging the wrong binary, omitting the file or changing its suffix.
for ((target, platform) in mapOf("js" to "js", "wasmJs" to "wasm")) {
    val manifest = layout.buildDirectory.file("$platform/packages/$name/package.json")
    val baseline = file("api/$name.$target.d.ts")
    val parity = tasks.register("check${target.replaceFirstChar { it.uppercase() }}PackageTypes") {
        dependsOn("${target}ProductionLibraryCompileSync", "${target}PackageJson")
        inputs.files(manifest, baseline)
        doLast {
            val json = manifest.get().asFile
            val types = (JsonSlurper().parse(json) as Map<*, *>)["types"]
            check(types is String && types.isNotBlank()) { "Missing types in $json" }
            val declaration = json.resolveSibling(types)
            check(declaration.readLines().dropLastWhile { it.isBlank() } == baseline.readLines()) {
                "$declaration differs from $baseline"
            }
        }
    }
    tasks.named("check") { dependsOn(parity) }
}

// Library first: with both binaries declared, the `.d.ts` tasks must link only the
// library. A wrong pick passes every baseline (both emit the same declarations),
// so check the producer each `.d.ts` build task depends on: the link task, or on KGP 2.5+
// the binary's own generation task (`jsProductionLibraryGenerateTypeScriptDefinitions`).
gradle.taskGraph.whenReady {
    val graph = this
    for (task in graph.allTasks.filter { it.name == "tsApiBuild" || it.name == "wasmTsApiBuild" }) {
        val links = graph.getDependencies(task).map { it.name }
            .filter { it.contains("Production") }
        check(links.isNotEmpty() && links.all { it.contains("ProductionLibrary") }) {
            "${task.name} must link only the library binary, but depends on $links"
        }
    }
}

apply(from = "../no-npm.gradle.kts")
