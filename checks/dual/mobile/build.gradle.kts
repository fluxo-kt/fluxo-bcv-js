plugins {
    kotlin("multiplatform")
    alias(libs.plugins.android.kmp)
    id("io.github.fluxo-kt.binary-compatibility-validator-js")
}

kotlin {
    android {
        namespace = "example.mobile"
        compileSdk = 36
    }
    js {
        nodejs()
        binaries.library()
    }
    sourceSets.getByName("commonMain").kotlin.srcDir("../src/commonMain/kotlin")
    if (project.hasProperty("drift")) sourceSets.getByName("commonMain").kotlin.srcDir("../drift")
}

// If BCV gains support for this target, the missing-task case needs a new fixture.
afterEvaluate {
    check("androidApiBuild" !in tasks.names)
    check("tsApiCheck" in tasks.names)
}
