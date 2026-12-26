plugins {
    kotlin("multiplatform")
    id("io.github.fluxo-kt.binary-compatibility-validator-js")
}

kotlin {
    jvm()
    js {
        nodejs()
        binaries.library()
    }
    sourceSets.getByName("commonMain").kotlin.srcDir("../src/commonMain/kotlin")
    // BCV 0.14 tests JVM source directories during task realization, before
    // the default hierarchy necessarily connects commonMain to jvmMain.
    sourceSets.getByName("jvmMain").kotlin.srcDir("../noExports")
    if (!project.hasProperty("externalOnly")) {
        @OptIn(org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation::class)
        abiValidation { }
    }
}

// Inspect the child, since the root emits its own successful lifecycle line.
afterEvaluate {
    val external = project.hasProperty("externalOnly") || project.hasProperty("bcvVersion")
    val disabled = project.hasProperty("ignoreChild") || project.hasProperty("disableChild")
    if (external && disabled) {
        check("tsApiCheck" !in tasks.names && "tsApiDump" !in tasks.names)
    } else {
        val expected = if (external) "build/signatures" else "api/ts"
        check(tasks.named("tsApiDump").get().description!!.contains("to $expected dir"))
        check("tsApiCheck" in tasks.names)
    }
}
