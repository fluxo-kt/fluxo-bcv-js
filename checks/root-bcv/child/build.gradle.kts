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

// The root's BCV must satisfy a preference for external BCV, as a local one does.
val preference = providers.gradleProperty("preferEmbedded").orNull?.toBooleanStrictOrNull()
preference?.let { fluxoBcvTs { preferEmbedded.set(it) } }

// A root trigger line says nothing about the child's opt-outs or baseline.
// `kotlinVersion` is 2.3, where the empty `abiValidation { }` above leaves validation off.
val external = preference == false ||
    listOf("externalOnly", "bcvVersion", "kotlinVersion").any(::hasProperty)
if (external && (hasProperty("ignoreChild") || hasProperty("disableChild"))) {
    afterEvaluate {
        check("tsApiCheck" !in tasks.names && "tsApiDump" !in tasks.names)
    }
} else {
    val expected = if (external) "build/signatures" else "api/ts"
    extra["expectedBaselines"] = mapOf("ts" to file("$expected/$name.js.d.ts"))
    apply(from = "../../baselines.gradle.kts")
}
