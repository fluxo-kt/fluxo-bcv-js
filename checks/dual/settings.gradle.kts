pluginManagement {
    repositories {
        gradlePluginPortal()
        if (providers.gradleProperty("androidKmp").isPresent) google()
    }
    includeBuild("../../")
    // `sweep` swaps in versions no other cell runs: an old BCV (`-PbcvVersion`)
    // and an older Kotlin (`-PkotlinVersion`), for configuration-only checks.
    val versionOverrides = mapOf(
        "org.jetbrains.kotlinx.binary-compatibility-validator" to "bcvVersion",
        "org.jetbrains.kotlin.multiplatform" to "kotlinVersion",
    ).mapNotNull { (id, key) -> providers.gradleProperty(key).orNull?.let { id to it } }.toMap()
    resolutionStrategy.eachPlugin {
        versionOverrides[requested.id.id]?.let { useVersion(it) }
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        if (providers.gradleProperty("androidKmp").isPresent) google()
    }
}

rootProject.name = "check-dual"
if (providers.gradleProperty("rootBcv").isPresent) {
    rootProject.buildFileName = "root-bcv.gradle.kts"
    include("child")
}
if (providers.gradleProperty("androidKmp").isPresent) include("mobile")
