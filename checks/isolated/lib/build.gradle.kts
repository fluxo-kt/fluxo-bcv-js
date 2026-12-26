// External BCV drives a shared directory with a single-file JVM dump.
plugins {
    kotlin("multiplatform")
    id("org.jetbrains.kotlinx.binary-compatibility-validator")
    id("io.github.fluxo-kt.binary-compatibility-validator-js")
}

kotlin {
    jvm()
    js {
        nodejs()
        binaries.library()
    }
}

// `sweep` plants a violation here. It is caught, as the plugin's `safe { }` would catch it.
if (providers.gradleProperty("plantViolation").isPresent) {
    runCatching { rootProject.extensions.findByName("planted") }
}
