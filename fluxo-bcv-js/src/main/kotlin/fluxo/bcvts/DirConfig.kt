/*
 * Contains code adapted from Kotlin/binary-compatibility-validator, changed for TypeScript.
 * Copyright 2016-2020 JetBrains s.r.o.
 * That code is under the Apache License 2.0, see NOTICE.
 */

package fluxo.bcvts

/**
 * A customized copy of the [kotlinx.validation.DirConfig].
 *
 * @see kotlinx.validation.DirConfig
 */
@Suppress("ClassName")
internal interface DirConfig {
    // Sharing a directory only couples the tasks when BCV syncs the whole
    // directory. Single-file BCV can leave every TypeScript output alone.
    class COMMON(val syncTarget: String? = null) : DirConfig

    /**
     * Target-based directory, used in multitarget setups.
     * For example, for the project with targets JVM and Android,
     * the resulting paths will be
     * `/api/jvm/project.api` and `/api/android/project.api`.
     */
    object TARGET_DIR : DirConfig
}
