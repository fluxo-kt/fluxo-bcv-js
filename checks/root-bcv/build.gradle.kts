// Only BCV configures the whole build. A local Fluxo application at the
// root would mask a child that cannot discover its own validator.
plugins {
    kotlin("multiplatform") version libs.versions.kotlin apply false
    id("org.jetbrains.kotlinx.binary-compatibility-validator") version libs.versions.bcvLatest
    id("io.github.fluxo-kt.binary-compatibility-validator-js") version libs.versions.fluxoBcvJs apply false
}

if (hasProperty("bcvVersion")) {
    // BCV 0.14 has no local KLIB producer in a JS-only project.
    apply(plugin = "io.github.fluxo-kt.binary-compatibility-validator-js")
}

apiValidation {
    apiDumpDirectory = "build/signatures"
    validationDisabled = project.hasProperty("disableChild")
    if (project.hasProperty("ignoreChild")) ignoredProjects.add("child")
}

// Kotlin installs the root Node and Yarn extensions while configuring the children.
gradle.projectsEvaluated { project.apply(from = "../no-npm.gradle.kts") }
