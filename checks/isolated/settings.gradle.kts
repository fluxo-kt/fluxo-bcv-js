// Isolated Projects smoke test: fails when this plugin touches another project's state, which
// is what the Plugin Portal flag `isolatedProjects` (fluxo-bcv-js/build.gradle.kts) promises
// it never does. A violation fails configuration, so the lane runs `--dry-run` and the cell
// has no sources, npm or Node.js.
//
// Consumes the PUBLISHED plugin, as checks/js-only does: fluxo-kmp-conf, which an
// `includeBuild("../../")` would configure too, breaks Isolated Projects itself.
pluginManagement {
    repositories {
        exclusiveContent {
            forRepository {
                maven { url = uri("../../fluxo-bcv-js/build/checks-repo") }
            }
            filter { includeGroupByRegex("io\\.github\\.fluxo-kt.*") }
        }
        gradlePluginPortal()
    }
    // Settings plugins cannot read the version catalog.
    val kotlinLatest = Regex("""(?m)^kotlinLatest\s*=\s*"(.+?)"""")
        .find(file("gradle/libs.versions.toml").readText())!!.groupValues[1]
    plugins {
        id("org.jetbrains.kotlin.ecosystem") version kotlinLatest
    }
}

plugins {
    // Kotlin's JS and Wasm targets support Isolated Projects only with this plugin and
    // `kotlin.npmIsolatedProjectsSupport=Preview`, both new in Kotlin 2.5.20-Beta1 (KT-80311).
    // It also puts the Kotlin Gradle plugin on the classpath, so build scripts name no version.
    id("org.jetbrains.kotlin.ecosystem")
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

rootProject.name = "check-isolated"

// Subprojects, because reaching into the root or a parent is the violation to catch.
include("lib", "embedded")
