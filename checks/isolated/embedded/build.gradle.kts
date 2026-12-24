// KGP's own `abiValidation { }` drives, no BCV.
plugins {
    kotlin("multiplatform")
    id("io.github.fluxo-kt.binary-compatibility-validator-js")
}

@OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
kotlin {
    @OptIn(org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation::class)
    abiValidation { }

    jvm()
    js {
        nodejs()
        binaries.library()
    }
    wasmJs {
        nodejs()
        binaries.library()
    }
}
