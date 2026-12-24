// One class loader for every plugin, shared by both modules.
plugins {
    kotlin("multiplatform") apply false
    alias(libs.plugins.kotlinx.binCompatValidator) apply false
    id("io.github.fluxo-kt.binary-compatibility-validator-js") version libs.versions.fluxoBcvJs apply false
}
