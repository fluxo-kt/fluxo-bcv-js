/*
 * Contains code adapted from Kotlin/binary-compatibility-validator, changed for TypeScript.
 * Copyright 2016-2020 JetBrains s.r.o.
 * That code is under the Apache License 2.0, see NOTICE.
 */

package fluxo.bcvts

import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.TaskContainer

/**
 * A customized copy of the [kotlinx.validation.DirConfig].
 *
 * @see kotlinx.validation.DirConfig
 */
@Suppress("ClassName")
internal interface DirConfig {
    // Sharing a directory only couples the tasks when BCV syncs the whole
    // directory. Single-file BCV can leave every TypeScript output alone.
    class COMMON(val sync: LegacyBcvSync? = null) : DirConfig

    /**
     * Target-based directory, used in multitarget setups.
     * For example, for the project with targets JVM and Android,
     * the resulting paths will be
     * `/api/jvm/project.api` and `/api/android/project.api`.
     */
    object TARGET_DIR : DirConfig
}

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
