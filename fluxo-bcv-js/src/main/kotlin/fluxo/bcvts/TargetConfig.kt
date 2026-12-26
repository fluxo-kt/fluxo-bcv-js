/*
 * Contains code adapted from Kotlin/binary-compatibility-validator, changed for TypeScript.
 * Copyright 2016-2020 JetBrains s.r.o.
 * That code is under the Apache License 2.0, see NOTICE.
 */

package fluxo.bcvts

import org.gradle.api.file.Directory
import org.gradle.api.provider.Provider

/**
 * Copy of the [kotlinx.validation.TargetConfig]
 *
 * @see kotlinx.validation.TargetConfig
 */
internal class TargetConfig(
    apiDumpDirectory: String,
    referenceDumpDir: Provider<Directory>,
    private val targetTsName: String,
    val targetName: String,
    dirConfig: DirConfig,
) {
    fun apiTaskName(suffix: String) = apiTaskName(targetTsName, suffix)

    // Apply the same suffix to both roots. KGP can move just the reference root.
    val apiDirName: String
    val apiDir: Provider<Directory>

    init {
        val perTarget = dirConfig == DirConfig.TARGET_DIR
        apiDirName = if (perTarget) "$apiDumpDirectory/$targetTsName" else apiDumpDirectory
        apiDir = if (perTarget) referenceDumpDir.map { it.dir(targetTsName) } else referenceDumpDir
    }
}

internal fun apiTaskName(targetName: String?, suffix: String) = when (targetName) {
    null, "" -> "api$suffix"
    else -> "${targetName}Api$suffix"
}

internal const val TS = "ts"
internal const val TS_CAP = "Ts"
