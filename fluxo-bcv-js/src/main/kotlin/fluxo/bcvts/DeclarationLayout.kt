/*
 * Contains code adapted from Kotlin/binary-compatibility-validator, changed for TypeScript.
 * Copyright 2016-2020 JetBrains s.r.o.
 * That code is under the Apache License 2.0, see NOTICE.
 */

package fluxo.bcvts

import org.gradle.api.Project
import org.gradle.api.file.Directory
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.TaskContainer
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.KotlinTarget
import java.io.File

internal const val SUFFIX_BUILD = "Build"
internal const val SUFFIX_DUMP = "Dump"
internal const val SUFFIX_CHECK = "Check"

private val BCV_PLATFORMS = arrayOf(KotlinPlatformType.jvm, KotlinPlatformType.androidJvm)

/** BCV's own naming, so its tasks can be found and ours read the same way. */
internal fun apiTaskName(targetName: String, suffix: String) = "${targetName}Api$suffix"

/** Where a module's declarations are generated and where their baselines are committed. */
internal class DeclarationLayout(
    private val generatedRoot: Provider<Directory>,
    private val baselineRoot: Provider<Directory>,
    // `api/ts/` and `api/wasmTs/` instead of one shared `api/`.
    private val dirPerTarget: Boolean,
    // Set only when an old BCV syncs the whole directory the declarations share with it.
    val legacySync: LegacyBcvSync? = null,
) {
    fun generatedDir(targetTsName: String) = generatedRoot.dirOf(targetTsName)

    fun baselineDir(targetTsName: String) = baselineRoot.dirOf(targetTsName)

    private fun Provider<Directory>.dirOf(targetTsName: String): Provider<Directory> =
        if (dirPerTarget) map { it.dir(targetTsName) } else this
}

/** Follows the validator that drives the checks: BCV, or KGP when [bcv] is null. */
internal fun Project.declarationLayout(
    bcv: ExternalBcv?,
    targets: Iterable<KotlinTarget>,
): DeclarationLayout {
    val dumpDirectory = bcv?.dumpDirectory ?: DEFAULT_API_DIR
    val generatedRoot = layout.buildDirectory.dir(dumpDirectory)
    val projectDumpDir = layout.projectDirectory.dir(dumpDirectory)
    val baselineRoot = provider { projectDumpDir }
    if (bcv == null) {
        // Next to KGP's own ABI dumps, wherever the user moved them.
        val kgpDumpDir = kgpReferenceDumpDirCompat?.orElse(projectDumpDir)
        return DeclarationLayout(generatedRoot, kgpDumpDir ?: baselineRoot, dirPerTarget = true)
    }

    val bcvTargets = targets.filter { it.platformType in BCV_PLATFORMS }
    // A target object can exist without BCV tasks (e.g. an Android target disabled by CI
    // target filtering), and `tasks.named` would throw for it.
    val validated = bcvTargets.singleOrNull()?.name
        ?.takeIf { apiTaskName(it, SUFFIX_CHECK) in tasks.names }
    val dirPerTarget = when (bcvTargets.size) {
        0 -> false

        // Without its tasks the layout of the unfiltered build is unknowable from here
        // (filtered targets are invisible), so follow the committed baselines.
        1 -> validated == null && !projectDumpDir.asFile.containsDeclarations()

        else -> true
    }
    val legacySync = validated?.takeIf { bcv.syncsTree }?.let { LegacyBcvSync(tasks, it) }
    return DeclarationLayout(generatedRoot, baselineRoot, dirPerTarget, legacySync)
}

private fun File.containsDeclarations(): Boolean =
    listFiles { f -> f.name.endsWith(EXT) }?.isNotEmpty() == true

// One legacy JVM task graph shares the directory with every TypeScript target.
internal class LegacyBcvSync(tasks: TaskContainer, target: String) {
    val build = tasks.named(apiTaskName(target, SUFFIX_BUILD))
    val dump = tasks.named(apiTaskName(target, SUFFIX_DUMP))
    val check = tasks.named(apiTaskName(target, SUFFIX_CHECK))

    // A module without a TS producer has no generated files to clean.
    val cleaner by lazy {
        tasks.maybeRegister(check.name + "TsCompatCleaner").also { cleanup ->
            check.configure { dependsOn(cleanup) }
        }
    }

    init {
        // Sync copies matching sources AND deletes unmatched destinations. Guard
        // both sides even for targets removed from this build.
        dump.configure {
            if (this is Sync) {
                val declarations = "**/*$EXT"
                exclude(declarations)
                preserve { include(declarations) }
            }
        }
        // Only order requested tasks. A check must never refresh its own baseline.
        check.configure { mustRunAfter(dump) }
    }
}
