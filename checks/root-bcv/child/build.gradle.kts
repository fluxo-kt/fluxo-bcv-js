plugins {
    kotlin("multiplatform")
    id("io.github.fluxo-kt.binary-compatibility-validator-js")
}

kotlin {
    if (!project.hasProperty("jsChild")) jvm()
    js {
        nodejs()
        binaries.library()
    }
    val sources = sourceSets.getByName("commonMain").kotlin
    sources.srcDir("../../dual/src/commonMain/kotlin")
    // No jvmMain directory. BCV 0.14 can disable the JVM task independently
    // of module validation, which must still check JS.
    if (project.hasProperty("drift")) sources.srcDir("../../dual/drift")
    if (!project.hasProperty("externalOnly")) {
        @OptIn(org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation::class)
        abiValidation { }
    }
}

// Check the actual child tasks. A trigger line alone cannot prove they exist.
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
