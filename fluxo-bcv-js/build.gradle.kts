import org.gradle.plugin.compatibility.compatibility

plugins {
    alias(libs.plugins.kotlin.jvm)
    // Sigstore keyless signing — applied here so it observes every
    // `MavenPublication` registered by `fkcSetupGradlePlugin` (the
    // plugin JAR AND the plugin marker POM). Hooks into `publish*` via
    // the underlying `sigstoreSign*Publication` tasks. fluxo-kmp-conf skips
    // them for local, `file:` and snapshot publishes, so `publishToMavenLocal`
    // doesn't block on browser-OIDC; in CI they use GitHub Actions OIDC.
    alias(libs.plugins.sigstore.sign)
}

val pluginId = "io.github.fluxo-kt.binary-compatibility-validator-js"
val pluginVersion = libs.versions.fluxoBcvJs.get()

group = "io.github.fluxo-kt"
description = "TypeScript API support for KotlinX Binary Compatibility Validator" +
    " (JS, WASM targets)." +
    "\nAllows dumping TypeScript definitions of a JS or WASM part" +
    " of a Kotlin multiplatform library" +
    " that's public in the sense of npm package visibility," +
    " and ensures that the public definitions haven’t been changed in a way" +
    " that makes this change binary incompatible."

fkcSetupGradlePlugin(
    pluginId = pluginId,
    pluginName = "fluxo-bcv-ts",
    pluginClass = "fluxo.bcvts.FluxoBcvTsPlugin",
    displayName = "Fluxo BCV TS",
    tags = listOf(
        "kotlin",
        "kotlin-multiplatform",
        "kotlin-js",
        "api-management",
        "binary-compatibility",
        "javascript",
        "typescript",
    ),
    kotlin = {
        compilerOptions.freeCompilerArgs.add("-Xskip-metadata-version-check")
    },
) {
    githubProject = "fluxo-kt/fluxo-bcv-js"
    // `-Xjdk-release=1.8`: the compiler rejects JDK 9+ API calls, which would
    // otherwise compile fine on our JDK 21 and crash on consumers' Java 8-era
    // runtime paths.
    // No equivalent compile-time guard exists for the Kotlin stdlib: it comes
    // from `gradleApi()` (the BUILDING Gradle's embedded stdlib, 2.x), not from
    // a resolvable dependency, so it cannot be pinned to Gradle 7.6's 1.7.10.
    // `checkKotlinStdlibLinks` in `checks/js-only` looks every stdlib call of
    // the published jar up in Gradle 7.6's own stdlib instead.
    useJdkRelease = true
    // fluxo-kmp-conf 0.13+ defaults both to false: without them `check` runs
    // neither Detekt (`detekt.yml`) nor Android Lint
    // for JVM modules, and the CI SARIF uploads stay empty.
    setupVerification = true
    enableGenericAndroidLint = true
    setupCoroutines = false
    allWarningsAsErrors = false
    // Test-only flag (fluxo-kmp-conf `KotlinConfigSetup.kt`): gates the
    // `LATEST_KOTLIN_LANG_VERSION` overlay for `compileTestKotlin`,
    // NOT main compilation of the published JAR. Plugin has no tests
    // today, so the flag is a no-op now; disabled to defang the trap
    // that adding tests later would inherit RC-flavoured language
    // version by default.
    experimentalLatestCompilation = false

    publicationConfig {
        version = pluginVersion
        developerId = "amal"
        developerName = "Artyom Shendrik"
        developerEmail = "artyom.shendrik@gmail.com"
        inceptionYear = "2023"
        // Without these two the POM says Apache 2.0, fluxo-kmp-conf's default. The URL names the
        // tag, not a branch: a published version keeps the license it was released with.
        // Never list Apache 2.0 beside it for the BCV-derived files: Maven reads several licenses
        // as a choice, so the whole plugin would be offered under Apache. The jars carry both texts.
        licenseName = "MIT + No Capture License (MITNC-1.1)"
        licenseUrl = "https://github.com/fluxo-kt/fluxo-bcv-js/blob/v$pluginVersion/LICENSE"
        // This block alone turns on fluxo-kmp-conf's maven-publish setup
        // (0.16+, no Vanniktech): artifactId `fluxo-bcv-ts` (the plugin
        // name), the marker version, POM url/licence/developer/scm and
        // `gradlePlugin.{website,vcsUrl}` all derive from `githubProject`
        // and the values here. A non-file publish (incl. `publishPlugins`)
        // refuses to run without the SIGNING_KEY PGP key; `release.yml`
        // passes it.
    }

    apiValidation {
        nonPublicMarkers.add("kotlin.jvm.JvmSynthetic")
        // sealed classes constructors are not actually public
        ignoredClasses.add("kotlin.jvm.internal.DefaultConstructorMarker")
    }
}

// fluxo-kmp-conf sets the POM `<name>` to the artifactId; keep the human
// name that 1.0.x-1.1.x published. `projectName` would rename the artifact.
publishing.publications.withType<MavenPublication>().configureEach {
    pom { name.set("Fluxo BCV TS") }
}

// Both licenses require their text in every copy, and consumers get only the jars.
val licenseFiles = rootProject.layout.projectDirectory.files("LICENSE", "LICENSE-APACHE")
tasks.withType<Jar>().configureEach {
    metaInf { from(licenseFiles) }
}

// Build-local Maven repo that `checks/js-only` resolves this plugin from.
// The floor cell runs the oldest supported Gradle, which cannot BUILD this
// plugin (KGP 2.x and plugin-publish 2.x need newer Gradle), so
// it cannot `includeBuild` the sources like the other cells. Consuming the
// published marker + `.module` + jar instead also tests the published
// coordinates end to end. Filled by `publishAllPublicationsToChecksRepository`.
publishing.repositories.maven {
    name = "checks"
    url = uri(layout.buildDirectory.dir("checks-repo"))
}

val pluginExt = extensions
    .getByType(org.gradle.plugin.devel.GradlePluginDevelopmentExtension::class.java)

// Plugin Portal feature-compatibility declaration (DSL from Gradle's
// compatibility-plugin, applied by plugin-publish 2.2+).
// - configurationCache: every check cell runs under strict CC
//   (checks/gradle.properties: problems=fail, max-problems=0).
// - isolatedProjects: the plugin reads and changes only the project it is applied
//   to; `checks/isolated` fails when that stops being true.
pluginExt.plugins.named("fluxo-bcv-ts") {
    compatibility {
        features {
            configurationCache.set(true)
            isolatedProjects.set(true)
        }
    }
}

tasks.matching { it.name == "publishPlugins" }.configureEach {
    dependsOn(tasks.matching { it.name.startsWith("sigstoreSign") })
}

// Named so `check` fails ("Task with path 'detektMain' not found") when a
// fluxo-kmp-conf change stops creating Detekt or Lint tasks; it once turned
// both off by default and `check` stayed green while running neither.
tasks.named("check") { dependsOn("detektMain", "lint") }

// The shipped classes must stay class-file major 52 (Java 8): Gradle 7.6, the supported
// floor, still runs on Java 8, and no lane does. fluxo-kmp-conf applies `javaLangTarget`
// (version catalog) and has changed defaults silently before; `useJdkRelease` does not
// stop a raised target (`javaLangTarget = "11"` compiles cleanly with it on).
// Checked on `classes`, so it covers both the Java and the Kotlin output.
tasks.named("classes") {
    val classFiles = sourceSets.main.get().output.classesDirs.asFileTree
        .matching { include("**/*.class") }
    doLast {
        val raised = classFiles.filter { f ->
            f.inputStream().use { it.skip(6); (it.read() shl 8) or it.read() } != 52
        }.files
        check(raised.isEmpty()) {
            "Class files above Java 8 (major 52): $raised. " +
                "Keep `javaLangTarget = 1.8` in gradle/libs.versions.toml."
        }
    }
}

// `.kotlin_module` only tells Kotlin compilers about top-level functions, and the
// plugin has no public ones. Its format follows this build's Kotlin, and an older
// Kotlin reading the jar (any Gradle whose embedded Kotlin compiles consumer build
// logic) refuses the whole jar over it. With the public types in Java, dropping it
// makes the compiler version of this build invisible to consumers.
tasks.named<Jar>("jar") { exclude("META-INF/*.kotlin_module") }

configurations.implementation {
    exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib")
    exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib-jdk7")
    exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib-jdk8")
    // Kotlin 2.0 renamed the metadata-jvm artifact: old coordinate
    // `org.jetbrains.kotlinx:kotlinx-metadata-jvm` was moved into the
    // main `org.jetbrains.kotlin` group. BCV ≤ 0.15 still pulls the
    // legacy coordinate; BCV 0.16+ (#255) pulls the renamed one. Both
    // excludes are required to cover the supported compat matrix
    // (bcvMin = 0.8.0 floor up to bcvLatest).
    exclude(group = "org.jetbrains.kotlinx", module = "kotlinx-metadata-jvm")
    exclude(group = "org.jetbrains.kotlin", module = "kotlin-metadata-jvm")
    exclude(group = "org.ow2.asm")
}

dependencies {
    compileOnly(libs.plugin.kotlin)
    compileOnly(libs.plugin.binCompatValidator)
    implementation(libs.diffutils)
}

// Single source of truth for the supported-Kotlin floor: read
// `kotlinMin` from the version catalog and emit a generated
// `internal const val KOTLIN_MIN_VERSION` so source code and the
// matrix can never drift apart.
val genKotlinMinVersion = tasks.register("genKotlinMinVersion") {
    // Capture script-level Providers into local vals BEFORE doLast so
    // configuration-cache serialisation doesn't try to walk back to
    // the Build_gradle script object (per AGENTS.md gotcha).
    val kotlinMin: Provider<String> = libs.versions.kotlinMin
    val outDir: Provider<Directory> =
        project.layout.buildDirectory.dir("generated/sources/kotlinMin/kotlin")
    inputs.property("kotlinMin", kotlinMin)
    outputs.dir(outDir)
    doLast {
        val out = outDir.get().file("fluxo/bcvts/KotlinMinVersion.kt").asFile
        out.parentFile.mkdirs()
        out.writeText(
            "package fluxo.bcvts\n\n" +
                "internal const val KOTLIN_MIN_VERSION: String = \"${kotlinMin.get()}\"\n",
        )
    }
}
// Pass the TaskProvider so Gradle infers the producer relation for
// every Kotlin compile task consuming `main` sources — including
// `compileExperimentalLatestKotlin` from fluxo-kmp-conf's overlay.
kotlin.sourceSets["main"].kotlin.srcDir(genKotlinMinVersion)
