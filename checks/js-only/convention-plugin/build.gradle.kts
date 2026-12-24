// A consumer's `kotlin-dsl` convention plugin that names the plugin's public types.
// Gradle compiles it with its embedded Kotlin (1.7.10 here) and, unlike a build
// script, WITH the metadata version check, so it fails as soon as a public type or
// a `.kotlin_module` file carries metadata newer than that Kotlin. No other lane
// sees that: a jar can pass every build-script cell and still break these users on
// every Gradle 8.
plugins {
    `kotlin-dsl`
}

repositories {
    exclusiveContent {
        forRepository {
            maven { url = uri("../../../fluxo-bcv-js/build/checks-repo") }
        }
        filter { includeGroupByRegex("io\\.github\\.fluxo-kt.*") }
    }
    mavenCentral()
    gradlePluginPortal()
}

dependencies {
    implementation("io.github.fluxo-kt:fluxo-bcv-ts:${libs.versions.fluxoBcvJs.get()}")
}
