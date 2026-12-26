pluginManagement {
    val published = providers.gradleProperty("publishedPlugin").isPresent
    repositories {
        // A missing local marker must never fall through to the Portal release.
        if (published) {
            exclusiveContent {
                forRepository {
                    maven { url = uri("../../fluxo-bcv-js/build/checks-repo") }
                }
                filter { includeGroupByRegex("io\\.github\\.fluxo-kt.*") }
            }
        }
        gradlePluginPortal()
        if (providers.gradleProperty("androidKmp").isPresent) google()
    }
    // Direct baseline refreshes still need the source build.
    if (!published) includeBuild("../../")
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

// Both builds use these settings, but only the root-applied validator has children.
if (rootDir.name == "root-bcv") {
    include("child")
    if (providers.gradleProperty("androidKmp").isPresent) include("mobile")
} else {
    rootProject.name = "check-dual"
}
