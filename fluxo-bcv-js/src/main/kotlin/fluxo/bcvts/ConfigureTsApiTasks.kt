/*
 * Contains code adapted from Kotlin/binary-compatibility-validator, changed for TypeScript.
 * Copyright 2016-2020 JetBrains s.r.o.
 * That code is under the Apache License 2.0, see NOTICE.
 */

@file:Suppress("KDocUnresolvedReference")

package fluxo.bcvts

import org.gradle.api.DomainObjectCollection
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.RegularFile
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskProvider
import org.gradle.language.base.plugins.LifecycleBasePlugin.CHECK_TASK_NAME
import org.gradle.language.base.plugins.LifecycleBasePlugin.VERIFICATION_GROUP
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinSingleTargetExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinTarget
import java.nio.file.Files

// `.d.ts` is the canonical TypeScript declaration extension; `.d.mts`
// is its ECMAScript Module sibling — same declaration grammar, different
// module-resolution semantics. Kotlin/Wasm-JS emits `.d.mts` (since
// some 2.x point release between 2.0 and 2.3) while Kotlin/JS still
// emits `.d.ts`. Recognise both so wasmJs validation keeps working
// across the matrix. Our output dump uses `.d.ts` exclusively — it's
// the artifact consumers grep/diff, not Kotlin's emission.
internal const val EXT = ".d.ts"
internal val SRC_EXTS = listOf(EXT, ".d.mts")

internal const val KTS_API = "Kotlin/TypeScript API"

private const val OTHER_GROUP = "other"

/**
 * A null BCV means KGP owns the layout and BCV opt-outs have no effect.
 * @see kotlinx.validation.BinaryCompatibilityValidatorPlugin.configureMultiplatformPlugin
 */
internal fun Project.configureTsApiTasks(bcv: ExternalBcv?) {
    if (!validateKotlinVersion()) {
        return
    }
    if (bcv?.enabled == false) {
        logger.info("{} checks are disabled for {}", KTS_API, path)
        return
    }

    val targets = when (val kotlin = kotlinExtensionCompat) {
        is KotlinMultiplatformExtension -> kotlin.targets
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

    // BCV's umbrella tasks. A raw Kotlin/JS module or a KGP-only one has none, so create them.
    val apiDump = tasks.maybeRegister("apiDump")
    val apiCheck = tasks.maybeRegister("apiCheck")
    tasks.matching { it.name == CHECK_TASK_NAME }.configureEach {
        dependsOn(apiCheck)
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
    if (extensions.getByType(FluxoBcvTsExtension::class.java).wireToKgpAbi.get()) {
        tasks.matching { it.name == "checkKotlinAbi" }.configureEach {
            dependsOn(apiCheck)
        }
    }

    val layout = declarationLayout(bcv, targets)
    val configureTarget = { target: KotlinTarget ->
        if (target.isTsCompat && emitsDeclarations(target)) {
            configureTarget(target.name, layout, apiDump, apiCheck)
        }
    }
    if (targets is DomainObjectCollection<KotlinTarget>) {
        // Lazy configuration for Kotlin Multiplatform targets.
        targets.configureEach { configureTarget(this) }
    } else {
        targets.forEach(configureTarget)
    }
}

private fun Project.emitsDeclarations(target: KotlinTarget): Boolean {
    val emits = target.enableTypeScriptDefinitionsCompat()
    if (!emits) {
        // A TS-capable target with no tasks means the user's `.d.ts` baseline is
        // silently unenforced, so say it at warn level, never skip quietly.
        logger.warn(
            "{} checks are skipped for {} target '{}': " +
                "the legacy (non-IR) JS compiler emits no TypeScript definitions",
            KTS_API,
            path,
            target.name,
        )
    }
    return emits
}

/** Names the target's tasks and per-target directory: `js` is `ts`, `wasmJs` is `wasmTs`. */
private fun tsNameOf(targetName: String): String = when {
    targetName.equals("js", ignoreCase = true) -> "ts"

    targetName.contains("js", ignoreCase = true) ->
        targetName.replace("js", "Ts", ignoreCase = true)

    else -> targetName + "Ts"
}

private fun Project.configureTarget(
    targetName: String,
    layout: DeclarationLayout,
    commonApiDump: TaskProvider<Task>,
    commonApiCheck: TaskProvider<Task>,
) {
    val tsName = tsNameOf(targetName)
    val isMultiplatform = kotlinExtensionCompat is KotlinMultiplatformExtension
    val fileName = if (isMultiplatform) "$name.$targetName$EXT" else "$name$EXT"
    val buildFile = layout.generatedDir(tsName).map { it.file(fileName) }
    val baseline = layout.baselineDir(tsName).map { it.file(fileName) }

    val apiBuild = task<KotlinTsApiBuildTask>(apiTaskName(tsName, SUFFIX_BUILD)) {
        group = OTHER_GROUP
        outputFile.set(buildFile)
        requireSeparateBaseline(buildFile, baseline)
    }
    collectDeclarations(targetName, apiBuild)

    val apiDump = task<KotlinTsApiDumpTask>(apiTaskName(tsName, SUFFIX_DUMP)) {
        isEnabled = apiBuild.get().enabled
        group = OTHER_GROUP

        // Show the selected layout with the same separator on every OS.
        val dirName = baseline.get().asFile.parentFile
            .relativeToOrSelf(project.projectDir).invariantSeparatorsPath
        description = "Syncs API from build dir to $dirName dir for :${project.name}"

        dependsOn(apiBuild)
        builtFile.set(buildFile)
        referenceFile.set(baseline)
    }

    // Not BCV's `KotlinApiCompareTask`: BCV 0.15 replaced its plain setters with lazy
    // properties, and a call to the wrong shape fails at task realization, past any
    // `try`/`catch` around the configuration.
    val apiCheck = task<KotlinTsApiCompareTask>(apiTaskName(tsName, SUFFIX_CHECK)) {
        isEnabled = apiBuild.get().enabled
        group = VERIFICATION_GROUP
        description = "Checks signatures of public TypeScript API against the " +
            "golden value in API folder for :${project.name}"
        dependsOn(apiBuild)
        // It reads the baseline the dump writes: without an order, Gradle rejects
        // `./gradlew apiDump apiCheck` (an output used without a declared dependency).
        mustRunAfter(apiDump)
        projectApiFile = baseline.get().asFile
        apiBuildFile = buildFile.get().asFile
    }

    layout.legacySync?.let { sync ->
        sync.cleanBeforeCheck(buildFile, baseline)
        apiBuild.configure { mustRunAfter(sync.cleaner, sync.build, sync.check) }

        // Gradle tracks the entire Sync destination, including preserved files.
        // Order consumers when both tasks run without pulling in the JVM dump.
        apiDump.configure { mustRunAfter(sync.dump) }
        apiCheck.configure { mustRunAfter(sync.dump) }
    }

    commonApiDump.configure { dependsOn(apiDump) }
    commonApiCheck.configure { dependsOn(apiCheck) }
}

/** Legacy BCV expects exactly one JVM file in the shared directory at check time. */
private fun LegacyBcvSync.cleanBeforeCheck(
    buildFile: Provider<RegularFile>,
    baseline: Provider<RegularFile>,
) {
    val bcvCheckTaskName = check.name
    cleaner.configure {
        group = OTHER_GROUP
        requireSeparateBaseline(buildFile, baseline)
        // Declared, so Gradle forgets its cached state of the file: an
        // undeclared delete let file-system watching still report it present,
        // the build task then ran as UP-TO-DATE and `apiCheck` found no input.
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
}

// A provider transform can freeze file identity in the configuration cache.
// onlyIf runs before up-to-date checks too. Throw on a collision because
// skipping the writer would still let the comparison use stale output.
private fun Task.requireSeparateBaseline(
    buildFile: Provider<RegularFile>,
    baseline: Provider<RegularFile>,
) {
    val taskLogger = logger
    onlyIf {
        val output = buildFile.get().asFile
        val reference = baseline.get().asFile
        val sameFile = if (output.exists() && reference.exists()) {
            Files.isSameFile(output.toPath(), reference.toPath())
        } else {
            output.canonicalFile == reference.canonicalFile
        }
        if (sameFile) {
            // Gradle hides the predicate's cause unless the user asks for a stack trace.
            val message = "Baseline $reference must be separate from the generated API $output. " +
                "Move the reference directory outside the build output."
            taskLogger.error(message)
            error(message)
        }
        true
    }
}
