/*
 * Contains code adapted from Kotlin/binary-compatibility-validator, changed for TypeScript.
 * Copyright 2016-2020 JetBrains s.r.o.
 * That code is under the Apache License 2.0, see NOTICE.
 */

@file:Suppress(
    "CyclomaticComplexMethod",
    "KDocUnresolvedReference",
    "KotlinConstantConditions",
    "LongMethod",
    "LongParameterList",
)

package fluxo.bcvts

import org.gradle.api.DomainObjectCollection
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.Directory
import org.gradle.api.file.RegularFile
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskProvider
import org.gradle.language.base.plugins.LifecycleBasePlugin.CHECK_TASK_NAME
import org.gradle.language.base.plugins.LifecycleBasePlugin.VERIFICATION_GROUP
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinSingleTargetExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.KotlinTarget
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrLink
import java.nio.file.Files

// `.d.ts` is the canonical TypeScript declaration extension; `.d.mts`
// is its ECMAScript Module sibling — same declaration grammar, different
// module-resolution semantics. Kotlin/Wasm-JS emits `.d.mts` (since
// some 2.x point release between 2.0 and 2.3) while Kotlin/JS still
// emits `.d.ts`. Recognise both so wasmJs validation keeps working
// across the matrix. Our output dump uses `.d.ts` exclusively — it's
// the artifact consumers grep/diff, not Kotlin's emission.
private const val EXT = ".d.ts"
internal val SRC_EXTS = listOf(EXT, ".d.mts")
private const val API = "api"
private const val SUFFIX_BUILD = "Build"
private const val SUFFIX_DUMP = "Dump"
private const val SUFFIX_CHECK = "Check"
private const val OTHER_GROUP = "other"
private const val PRODUCTION_LINK_TASK_PREFIX = "compileProduction"
private const val LIBRARY_LINK_TASK_PREFIX = "${PRODUCTION_LINK_TASK_PREFIX}Library"

internal const val KTS_API = "Kotlin/TypeScript API"

private val BCV_PLATFORMS = arrayOf(
    KotlinPlatformType.jvm,
    KotlinPlatformType.androidJvm,
)

/**
 * A null BCV means KGP owns the layout and BCV opt-outs have no effect.
 * @see kotlinx.validation.BinaryCompatibilityValidatorPlugin.configureMultiplatformPlugin
 */
internal fun Project.configureTsApiTasks(bcv: ExternalBcv?) {
    if (!validateKotlinVersion()) {
        return
    }

    val useEmbedded = bcv == null
    if (bcv?.enabled == false) {
        logger.info("{} checks are disabled for {}", KTS_API, path)
        return
    }

    var singleTarget = true
    val targets = when (val kotlin = kotlinExtensionCompat) {
        is KotlinMultiplatformExtension -> {
            singleTarget = false
            kotlin.targets
        }

        is KotlinSingleTargetExtension<*> -> listOf(kotlin.target)

        else -> emptyList()
    }
    if (targets.none(KotlinTarget::isTsCompat)) {
        logger.warn(
            "{} checks are disabled for {} as no compatible targets found",
            KTS_API,
            path,
        )
    }

    // `dumpDirectory` (relative) also names the build output dir, which COMMON
    // mode shares with BCV. Baselines are read and written in `referenceDumpDir`:
    // embedded mode follows KGP's `referenceDumpDir`, so `.d.ts` baselines sit
    // next to KGP's own ABI dumps wherever the user moved them.
    val dumpDirectory = bcv?.dumpDirectory ?: DEFAULT_API_DIR
    val defaultDumpDir = layout.projectDirectory.dir(dumpDirectory)
    val referenceDumpDir: Provider<Directory> =
        (if (useEmbedded) kgpReferenceDumpDirCompat?.orElse(defaultDumpDir) else null)
            ?: provider { defaultDumpDir }

    // Common BCV tasks for multiplatform
    // Create the own ones (for the raw Kotlin/JS module)
    val apiDump = "$API$SUFFIX_DUMP".let { tasks.maybeRegister(it) }
    val apiCheck = "$API$SUFFIX_CHECK".let { taskName ->
        tasks.maybeRegister(taskName).also { t ->
            tasks.matching { it.name == CHECK_TASK_NAME }.configureEach {
                dependsOn(t)
            }
        }
    }

    // Opt-in: wire `:apiCheck` to also run when KGP's `:checkKotlinAbi`
    // runs, so `./gradlew checkKotlinAbi` performs `.d.ts` validation in
    // addition to KLIB ABI. Off by default — `:check` already triggers
    // `:apiCheck` via the umbrella, so piggy-backing onto the focused
    // KGP task would surprise users running it directly.
    //
    // `tasks.matching { }` is lazy and tolerates absence of the KGP
    // task; `tasks.named("checkKotlinAbi")` would throw when embedded
    // ABI validation is not enabled, defeating fail-closed semantics.
    val ext = extensions.findByType(FluxoBcvTsExtension::class.java)
    if (ext?.wireToKgpAbi?.orNull == true) {
        tasks.matching { it.name == "checkKotlinAbi" }.configureEach {
            dependsOn(apiCheck)
        }
    }

    // Follow the strategy of a BCV plugin.
    // API isn't overrided in any way as an extension is different.
    // The `COMMON` strategy wires `bcvCheckCleaner` tasks against BCV's
    // `${target}ApiCheck`; that task only exists when the external BCV
    // plugin is applied, and only matters when BCV drives. Embedded mode
    // (no BCV, or `preferEmbedded = true`) is always `TARGET_DIR`, so the
    // cleaner branch is never reached, whatever BCV-platform targets exist.
    val dirConfig = if (useEmbedded) {
        DirConfig.TARGET_DIR
    } else {
        val bcvTargets = targets.filter {
            it.platformType in BCV_PLATFORMS
        }
        val single = bcvTargets.singleOrNull()?.name
        when {
            bcvTargets.size > 1 -> DirConfig.TARGET_DIR

            single == null -> DirConfig.COMMON(null)

            // A target object can exist without BCV tasks (e.g. an Android
            // target disabled by CI target filtering), so the COMMON wiring
            // to BCV's tasks must be skipped (`tasks.named` would throw). The
            // layout of the unfiltered build is unknowable from here (filtered
            // targets are invisible), so follow the committed baselines:
            // top-level `.d.ts` in the dump dir means COMMON, else TARGET_DIR.
            apiTaskName(single, SUFFIX_CHECK) !in tasks.names -> {
                val hasCommonBaseline = defaultDumpDir.asFile
                    .listFiles { f -> f.name.endsWith(EXT) }?.isNotEmpty() == true
                if (hasCommonBaseline) DirConfig.COMMON(null) else DirConfig.TARGET_DIR
            }

            else -> DirConfig.COMMON(single)
        }
    }
    val state = FluxoBcvTsState(
        singleTarget = singleTarget,
        referenceDumpDir = referenceDumpDir,
        dirConfig = dirConfig,
        commonApiDump = apiDump,
        commonApiCheck = apiCheck,
        apiDumpDir = dumpDirectory,
    )

    if (targets is DomainObjectCollection<KotlinTarget>) {
        // Lazy configuration for Kotlin Multiplatform targets.
        targets.configureEach {
            configureTarget(target = this, state)
        }
    } else {
        for (target in targets) {
            configureTarget(target, state)
        }
    }
}

private fun Project.configureTarget(target: KotlinTarget, state: FluxoBcvTsState) {
    if (!target.isTsCompat) {
        return
    }

    val targetName = target.name
    if (!target.enableTypeScriptDefinitionsCompat()) {
        // A TS-capable target with no tasks means the user's `.d.ts` baseline is
        // silently unenforced, so say it at warn level, never skip quietly.
        logger.warn(
            "{} checks are skipped for {} target '{}': " +
                "the legacy (non-IR) JS compiler emits no TypeScript definitions",
            KTS_API,
            path,
            targetName,
        )
        return
    }

    // By name, because KGP's own objects hide the answer: on Kotlin 2.2+ the target's
    // `binaries` read as empty from here and the link task's `mode` is a compile error on 2.3+.
    // Every supported KGP names the task `compile[<Compilation>]<Binary>Kotlin<Target>`,
    // leaving `main` out. So the prefix picks production binaries of `main`, never of
    // `test`, and the suffix picks this target. Reading `names` creates no task.
    val linkTasks = tasks.withType(KotlinJsIrLink::class.java)
    val candidates = linkTasks.names.filter {
        it.startsWith(PRODUCTION_LINK_TASK_PREFIX) &&
            it.endsWith("Kotlin$targetName", ignoreCase = true)
    }

    // Wire ONE link task: each extra one is a whole production link per `apiBuild`,
    // for declarations that are byte-identical (library vs executable, checked on
    // Kotlin 2.5.0-Beta1 for js `.d.ts` and wasmJs `.d.mts`). Library first: it is
    // the npm-facing contract if the two ever diverge. KGP names the binary kind
    // right after `compile` (`compileProductionLibraryKotlinJs`), which a target name
    // containing "Library" cannot fake; if that naming drifts, the rank falls back
    // to name order, which stays deterministic across machines.
    val linkTaskName = candidates.minWithOrNull(
        compareBy({ !it.startsWith(LIBRARY_LINK_TASK_PREFIX) }, { it }),
    )
    logger.info(
        "{} uses {} for {} target (candidates: {})",
        KTS_API,
        linkTaskName,
        targetName,
        candidates,
    )
    // KGP 2.5+ writes the chosen binary's `.d.ts` in its own task (see `dtsGenerationTaskCompat`).
    val dtsTask = linkTaskName?.let { dtsGenerationTaskCompat(it, targetName) }
    val buildDir = layout.buildDirectory
    dtsTask?.configure { doFirst(ClearPreviousDeclarations(buildDir)) }
    val linkTask = linkTaskName?.let { linkTasks.named(it) }

    val targetTsName = targetName.let { n ->
        when {
            n.equals("js", ignoreCase = true) -> TS

            n.contains("js", ignoreCase = true) ->
                n.replace("js", TS_CAP, ignoreCase = true)

            else -> n + TS_CAP
        }
    }

    val targetConfig = TargetConfig(
        apiDumpDirectory = state.apiDumpDir,
        referenceDumpDir = state.referenceDumpDir,
        targetTsName = targetTsName,
        targetName = targetName,
        dirConfig = state.dirConfig,
    )
    configureKotlinCompilation(this, state, targetConfig, linkTask, dtsTask)
}

private fun configureKotlinCompilation(
    project: Project,
    state: FluxoBcvTsState,
    targetConfig: TargetConfig,
    linkTask: TaskProvider<KotlinJsIrLink>?,
    dtsTask: TaskProvider<*>?,
) {
    val buildFileName = when {
        state.singleTarget -> "${project.name}$EXT"
        else -> "${project.name}.${targetConfig.targetName}$EXT"
    }
    val buildDir = project.layout.buildDirectory.dir(targetConfig.apiDirName)
    val buildFile = buildDir.map { it.file(buildFileName) }
    val referenceFile = targetConfig.apiDir.map { it.file(buildFileName) }
    val buildTaskName = targetConfig.apiTaskName(SUFFIX_BUILD)
    val apiBuildTask = project.task<KotlinTsApiBuildTask>(buildTaskName) {
        group = OTHER_GROUP

        // One producer per binary. Combining both can yield two declarations, and
        // the library link alone writes none on KGP 2.5+.
        // `files(dtsTask)` is that task's only output folder. The explicit `dependsOn` is
        // required: the filtered tree alone did not order the build after it (KGP 2.5.0-RC2).
        if (dtsTask != null) {
            // Preserve the directory itself. A filtered tree loses the distinction
            // between an empty API and a missing generator output.
            generatedDefinitions.setFrom(dtsTask)
        } else if (linkTask != null) {
            val linkOutput = project.files(linkTask.flatMap { it.destinationDirectory })
            generatedDefinitions.setFrom(
                linkOutput.asFileTree.matching {
                    SRC_EXTS.forEach { ext -> this.include("*$ext") }
                },
            )
        }
        (dtsTask ?: linkTask)?.let { dependsOn(it) }

        // Reject collisions at the writer. Waiting until comparison would
        // let the build overwrite its own evidence, including via a hard link.
        outputFile.set(
            buildFile.zip(referenceFile) { generated, baseline ->
                val output = generated.asFile
                val reference = baseline.asFile
                val sameFile = if (output.exists() && reference.exists()) {
                    Files.isSameFile(output.toPath(), reference.toPath())
                } else {
                    output.canonicalFile == reference.canonicalFile
                }
                check(!sameFile) {
                    "Baseline $reference must be separate from the generated API $output. " +
                        "Move the reference directory outside the build output."
                }
                generated
            },
        )
    }

    project.configureCheckTasks(
        buildFile,
        referenceFile,
        apiBuildTask,
        state,
        targetConfig,
    )
}

private fun Project.configureCheckTasks(
    buildFile: Provider<RegularFile>,
    referenceFile: Provider<RegularFile>,
    apiBuildTask: TaskProvider<out Task>,
    state: FluxoBcvTsState,
    config: TargetConfig,
) {
    val apiDumpTaskName = config.apiTaskName(SUFFIX_DUMP)

    // Not BCV's `KotlinApiCompareTask`: BCV 0.15 replaced its plain setters with lazy
    // properties, and a call to the wrong shape fails at task realization, past any
    // `try`/`catch` around the configuration.
    val apiCheck = task<KotlinTsApiCompareTask>(config.apiTaskName(SUFFIX_CHECK)) {
        isEnabled = apiBuildTask.get().enabled
        group = VERIFICATION_GROUP
        description = "Checks signatures of public TypeScript API against the " +
            "golden value in API folder for :${project.name}"
        dependsOn(apiBuildTask)
        projectApiFile = referenceFile.get().asFile
        apiBuildFile = buildFile.get().asFile
    }

    val apiDump = task<KotlinTsApiDumpTask>(apiDumpTaskName) {
        isEnabled = apiBuildTask.get().enabled
        group = OTHER_GROUP

        // Reports the RESOLVED baseline dir (checks/dual's sweep asserts it per
        // trigger). `/` on every OS; absolute when outside the project.
        val dirName = config.apiDir.get().asFile
            .relativeToOrSelf(project.projectDir).invariantSeparatorsPath
        description = "Syncs API from build dir to $dirName dir for :${project.name}"

        dependsOn(apiBuildTask)
        builtFile.set(buildFile)
        this.referenceFile.set(referenceFile)
    }

    // Special case
    // BCV has the 'COMMON' dir strategy and uses 'api' dir for comparison.
    val dirConfig = state.dirConfig
    if (dirConfig is DirConfig.COMMON && dirConfig.bcvTargetName != null) {
        val bcvTargetName = dirConfig.bcvTargetName
        logger.info(
            "Special handling for BCV 'DirConfig.COMMON' strategy (bcvTargetName={})",
            bcvTargetName,
        )

        val bcvCheckTaskName = apiTaskName(bcvTargetName, SUFFIX_CHECK)
        val bcvBuild = tasks.named(apiTaskName(bcvTargetName, SUFFIX_BUILD))
        val bcvDump = tasks.named(apiTaskName(bcvTargetName, SUFFIX_DUMP))
        val bcvCheck = tasks.named(bcvCheckTaskName)

        // Avoid conflicts with bcvCheck task.
        // It doesn't like extra files in the build directory.
        // A `doLast` lambda is CC-safe here only because COMMON implies the
        // external BCV plugin (and its classes) is present; see KotlinTsApiDumpTask.
        val bcvCheckCleaner = tasks.maybeRegister(bcvCheckTaskName + "TsCompatCleaner") {
            group = OTHER_GROUP
            // Declared, so Gradle forgets its cached state of the file: an
            // undeclared delete let file-system watching still report it present,
            // `apiBuildTask` then ran as UP-TO-DATE and `apiCheck` found no input.
            destroyables.register(buildFile)
            doLast {
                val file = buildFile.get().asFile
                if (file.delete()) {
                    logger.info(
                        " >> Removed {} file for compatibility with '{}' task: {}",
                        KTS_API,
                        bcvCheckTaskName,
                        file,
                    )
                }
            }
        }
        bcvCheck.configure {
            dependsOn(bcvCheckCleaner)
        }
        apiBuildTask.configure {
            mustRunAfter(bcvCheckCleaner)
            mustRunAfter(bcvBuild)
            mustRunAfter(bcvCheck)
        }

        // BCV's dump task uses this output of 'jsApiBuild' task
        bcvDump.configure {
            dependsOn(apiBuildTask)
        }
    }

    // The check reads the baseline the dump writes: without an order, Gradle rejects
    // `./gradlew apiDump apiCheck` (an output used without a declared dependency).
    apiCheck.configure {
        mustRunAfter(apiDump)
    }
    state.commonApiDump.configure {
        dependsOn(apiDump)
    }
    state.commonApiCheck.configure {
        dependsOn(apiCheck)
    }
}
