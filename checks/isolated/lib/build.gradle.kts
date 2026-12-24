// External BCV drives; one JVM target, so the shared-directory cleaner wiring runs too.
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
