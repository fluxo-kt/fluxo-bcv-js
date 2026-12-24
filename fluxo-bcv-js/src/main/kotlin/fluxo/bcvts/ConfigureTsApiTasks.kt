/*
 * Contains code adapted from Kotlin/binary-compatibility-validator, changed for TypeScript.
 * Copyright 2016-2020 JetBrains s.r.o.
 * That code is under the Apache License 2.0, see LICENSE-APACHE.
 */

@file:Suppress(
    "CyclomaticComplexMethod",
    "KDocUnresolvedReference",
    "KotlinConstantConditions",
    "LongMethod",
    "LongParameterList",
)

package fluxo.bcvts

import kotlinx.validation.ApiValidationExtension
import org.gradle.api.DefaultTask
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
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation.Companion.MAIN_COMPILATION_NAME
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.KotlinTarget
import org.jetbrains.kotlin.gradle.targets.js.dsl.KotlinJsBinaryMode
import org.jetbrains.kotlin.gradle.targets.js.ir.JsBinary
import org.jetbrains.kotlin.gradle.targets.js.ir.JsIrBinary
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrLink

// `.d.ts` is the canonical TypeScript declaration extension; `.d.mts`
// is its ECMAScript Module sibling — same declaration grammar, different
// module-resolution semantics. Kotlin/Wasm-JS emits `.d.mts` (since
// some 2.x point release between 2.0 and 2.3) while Kotlin/JS still
// emits `.d.ts`. Recognise both so wasmJs validation keeps working
// across the matrix. Our output dump uses `.d.ts` exclusively — it's
// the artifact consumers grep/diff, not Kotlin's emission.
private const val EXT = ".d.ts"
private val SRC_EXTS = arrayOf(EXT, ".d.mts")
private const val API = "api"
private const val SUFFIX_BUILD = "Build"
private const val SUFFIX_DUMP = "Dump"
private const val SUFFIX_CHECK = "Check"
private const val OTHER_GROUP = "other"
private const val LIBRARY_LINK_TASK_PREFIX = "compileProductionLibrary"

internal const val KTS_API = "Kotlin/TypeScript API"

private val BCV_PLATFORMS = arrayOf(
    KotlinPlatformType.jvm,
    KotlinPlatformType.androidJvm,
)

// Default-on: only a driving BCV extension can opt the project out
// (globally disabled or in `ignoredProjects`). In embedded mode
// `bcv == null`, so checks stay enabled.
private fun apiCheckEnabled(projectName: String, bcv: ApiValidationExtension?): Boolean =
    bcv == null || (!bcv.validationDisabled && projectName !in bcv.ignoredProjects)

/**
 *
 * @see kotlinx.validation.BinaryCompatibilityValidatorPlugin.configureMultiplatformPlugin
 */
internal fun Project.configureTsApiTasks(useEmbedded: Boolean) {
    if (!validateKotlinVersion()) {
        return
    }

    // Embedded mode must not read BCV at all: its dump dir, layout and opt-outs
    // belong to the validator the user chose to leave.
    val bcv: ApiValidationExtension? = if (useEmbedded) null else apiValidationExtensionOrNull
    if (!apiCheckEnabled(name, bcv)) {
        logger.info("{} API checks are disabled for {}", KTS_API, path)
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
    val dumpDirectory = bcv.apiDumpDirectoryCompat
    val defaultDumpDir = layout.projectDirectory.dir(dumpDirectory)
    val referenceDumpDir: Provider<Directory> =
        (if (useEmbedded) kgpReferenceDumpDirCompat?.orElse(defaultDumpDir) else null)
            ?: provider { defaultDumpDir }

    // Common BCV tasks for multiplatform
    // Create the own ones (for the raw Kotlin/JS module)
    val apiDump = "$API$SUFFIX_DUMP".let { tasks.maybeRegister(it) }
    val apiCheck = "$API$SUFFIX_CHECK".let { taskName ->
        tasks.maybeRegister(taskName).also { t ->
            tasks.namedCompat { it == CHECK_TASK_NAME }.configureEach {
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
    val dirConfig = provider {
        if (useEmbedded) {
            return@provider DirConfig.TARGET_DIR
        }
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
        bcv = bcv,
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

    val compilations = target.jsCompilationsCompat
        ?.namedCompat { it == MAIN_COMPILATION_NAME }
        .orEmpty()

    if (compilations.isEmpty()) {
        // A TS-capable target with no tasks means the user's `.d.ts` baseline is
        // silently unenforced, so say it at warn level, never skip quietly.
        val reason = if (target.isLegacyJsCompat) {
            "the legacy (non-IR) JS compiler emits no TypeScript definitions"
        } else {
            "no main JS compilation found (compat shim drift? run with --debug)"
        }
        logger.warn(
            "{} checks are skipped for {} target '{}': {}",
            KTS_API,
            path,
            target.name,
            reason,
        )
        return
    }

    // Find the KotlinJsIrLink tasks in a few ways
    val binaries = LinkedHashSet<JsBinary>().also { binaries ->
        target.tsBinariesCompat?.let { binaries.addAll(it) }
        for (compilation in compilations) {
            if (logger.isDebugEnabled) {
                logger.debug(
                    " >> compilation {}: {} // {}",
                    compilation.name,
                    compilation,
                    compilation.javaClass,
                )
            }
            compilation.binariesCompat?.let { binaries.addAll(it) }
        }
    }.filterIsInstance<JsIrBinary>()
        .filter { it.mode == KotlinJsBinaryMode.PRODUCTION && it.generateTsCompat != false }

    if (logger.isDebugEnabled) {
        binaries.forEach {
            logger.debug(" >> binary {}: {} // {}", it.name, it, it.javaClass)
        }
    }

    val targetName = target.name
    // The target's own production binaries name its link tasks exactly. Matching
    // by task name is only the fallback for when the binaries shim reads nothing:
    // KGP names them `compile<Binary>Kotlin<Target>`, so the name must END with
    // this target (a `contains` also matched `jsLibrary`/`jsNode` tasks for `js`).
    val candidates: Set<KotlinJsIrLink> = binaries
        .mapTo(LinkedHashSet()) { it.linkTask.get() }
        .ifEmpty {
            target.project.tasks.withType(KotlinJsIrLink::class.java).matching {
                it.modeCompat == KotlinJsBinaryMode.PRODUCTION &&
                    !it.name.contains("Test", ignoreCase = true) &&
                    it.name.endsWith("Kotlin$targetName", ignoreCase = true)
            }
        }

    // Wire ONE link task: each extra one is a whole production link per `apiBuild`,
    // for declarations that are byte-identical (library vs executable, checked on
    // Kotlin 2.5.0-Beta1 for js `.d.ts` and wasmJs `.d.mts`). Library first: it is
    // the npm-facing contract if the two ever diverge. KGP names the binary kind
    // right after `compile` (`compileProductionLibraryKotlinJs`), which a target name
    // containing "Library" cannot fake; if that naming drifts, the rank falls back
    // to name order, which stays deterministic across machines.
    val linkTask = candidates.minWithOrNull(
        compareBy({ !it.name.startsWith(LIBRARY_LINK_TASK_PREFIX) }, { it.name }),
    )
    if (candidates.size > 1) {
        logger.info(
            "{} uses {} for {} target (candidates: {})",
            KTS_API,
            linkTask?.name,
            targetName,
            candidates.map { it.name },
        )
    }
    val linkTasks: Set<KotlinJsIrLink> = setOfNotNull(linkTask)
    // KGP 2.5+ writes the chosen binary's `.d.ts` in its own task (see `dtsGenerationTaskCompat`).
    val dtsTask = linkTask?.let { dtsGenerationTaskCompat(it, targetName) }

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
    configureKotlinCompilation(this, state, targetConfig, linkTasks, dtsTask)
}

private fun configureKotlinCompilation(
    project: Project,
    state: FluxoBcvTsState,
    targetConfig: TargetConfig,
    linkTasks: Set<KotlinJsIrLink>,
    dtsTask: TaskProvider<*>?,
) {
    val buildFileName = when {
        state.singleTarget -> "${project.name}$EXT"
        else -> "${project.name}.${targetConfig.targetName}$EXT"
    }
    val buildDir = project.layout.buildDirectory.dir(targetConfig.apiDirName)
    val buildFile = buildDir.map { it.file(buildFileName) }
    val buildTaskName = targetConfig.apiTaskName(SUFFIX_BUILD)
    val apiBuildTask = project.task<KotlinTsApiBuildTask>(buildTaskName) {
        // Don't enable task for empty umbrella modules
        isEnabled = apiCheckEnabled(this.project.name, state.bcv)
        group = OTHER_GROUP

        // One source, never both: the build task dumps the first file when several match
        // (reporting the ambiguity), so the generation task replaces the link output on KGP
        // 2.5+, where the library link writes no declarations, instead of joining it.
        // `files(dtsTask)` is that task's only output folder. The explicit `dependsOn` is
        // required: the filtered tree alone did not order the build after it (KGP 2.5.0-RC2).
        val sources = dtsTask?.let { listOf(project.files(it).asFileTree) }
            ?: linkTasks.map { it.destinationDirectory.asFileTree }
        generatedDefinitions.setFrom(
            sources.map { tree ->
                tree.matching { SRC_EXTS.forEach { ext -> this.include("*$ext") } }
            },
        )
        dependsOn(dtsTask ?: linkTasks)

        outputFile.set(buildFile)
    }

    project.configureCheckTasks(
        buildFile,
        apiBuildTask,
        state,
        targetConfig,
    )
}

private fun Project.configureCheckTasks(
    buildFile: Provider<RegularFile>,
    apiBuildTask: TaskProvider<out Task>,
    state: FluxoBcvTsState,
    config: TargetConfig,
) {
    val apiCheckTaskName = config.apiTaskName(SUFFIX_CHECK)
    val apiDumpTaskName = config.apiTaskName(SUFFIX_DUMP)

    val apiCheckDir = config.apiDir

    val apiCheck: TaskProvider<out DefaultTask>

    fun DefaultTask.configureApiCheckTask() {
        isEnabled = apiCheckEnabled(project.name, state.bcv) &&
            apiBuildTask.map { it.enabled }.getOrElse(true)
        group = VERIFICATION_GROUP
        description = "Checks signatures of public TypeScript API against the " +
            "golden value in API folder for :${project.name}"
        dependsOn(apiBuildTask)
    }

    val referenceFile = apiCheckDir.zip(buildFile) { dir, file ->
        dir.file(file.asFile.name)
    }

    fun registerCustomApiCheckTask() = task<KotlinTsApiCompareTask>(apiCheckTaskName) {
        configureApiCheckTask()
        compareApiDumps(
            referenceFile = referenceFile.get().asFile,
            buildFile = buildFile.get().asFile,
        )
    }

    val apiDump = task<KotlinTsApiDumpTask>(apiDumpTaskName) {
        isEnabled = apiCheckEnabled(project.name, state.bcv) &&
            apiBuildTask.map { it.enabled }.getOrElse(true)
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
    val dirConfig = config.dirConfig.get()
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

        apiCheck = registerCustomApiCheckTask()
    } else {
        // Always use the plugin's own `KotlinTsApiCompareTask` (a JVM-side
        // `java-diff-utils`-based comparator). Wrapping BCV's
        // `KotlinApiCompareTask` was attempted historically, but that path is
        // unsound across the supported BCV matrix:
        // - On BCV 0.8-0.14 the public surface is plain (non-lazy) field
        //   setters (`projectApiDir`, `nonExistingProjectApiDir`,
        //   `apiBuildDir`); on BCV 0.15+ it switched to `RegularFileProperty`
        //   (`projectApiFile.set(...)`, `generatedApiFile.set(...)`) and the
        //   old fields were removed.
        // - Property setters fire LAZILY at task realization, past the
        //   surrounding `try`/`catch (Throwable)` scope, so a
        //   `NoSuchMethodError` against the old shape would propagate as a
        //   build failure rather than re-routing.
        // - `KotlinTsApiCompareTask` already works against every supported
        //   BCV version; the only thing the wrapping ever bought us was
        //   BCV-style log formatting, which is cosmetic.
        // See AGENTS.md "Don't fight BCV; integrate" — custom tasks are
        // explicitly blessed where reflection into `KotlinApiCompareTask`
        // would be too brittle.
        apiCheck = registerCustomApiCheckTask()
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
