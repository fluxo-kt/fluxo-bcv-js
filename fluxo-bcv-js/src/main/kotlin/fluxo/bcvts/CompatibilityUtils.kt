@file:Suppress("KDocUnresolvedReference")

package fluxo.bcvts

import kotlinx.validation.ApiValidationExtension
import kotlinx.validation.KotlinApiBuildTask
import kotlinx.validation.KotlinKlibAbiBuildTask
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.plugins.ExtensionAware
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.TaskProvider
import org.jetbrains.kotlin.gradle.dsl.KotlinProjectExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.KotlinTarget
import org.jetbrains.kotlin.gradle.targets.js.KotlinWasmTargetType
import org.jetbrains.kotlin.gradle.targets.js.dsl.KotlinJsTargetDsl
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrTarget

/**
 * A path to a directory containing an API dump.
 * The path should be relative to the project's root directory
 * and should resolve to its subdirectory.
 * By default, it's `api`.
 *
 * It was a constant in the old version of the plugin, before 0.14.0.
 *
 * @see ApiValidationExtension.apiDumpDirectory
 * @see kotlinx.validation.API_DIR
 */
internal val ApiValidationExtension.apiDumpDirectoryCompat: String
    get() = safe { apiDumpDirectory } ?: DEFAULT_API_DIR

internal const val DEFAULT_API_DIR = "api"

/**
 * Get the extension manually instead of `kotlinExtension` helper to support old Kotlin.
 *
 * @see org.jetbrains.kotlin.gradle.dsl.kotlinExtension
 * @see org.jetbrains.kotlin.gradle.dsl.multiplatformExtension
 * @see org.jetbrains.kotlin.gradle.dsl.KOTLIN_PROJECT_EXTENSION_NAME ("kotlin")
 */
internal val Project.kotlinExtensionCompat: KotlinProjectExtension
    get() = extensions.getByName("kotlin") as KotlinProjectExtension

/**
 * True for a JS or Wasm-JS target, so it gets TS API tasks. Kotlin emits no
 * declarations for wasmWasi.
 */
internal val KotlinTarget.isTsCompat: Boolean
    get() = platformType == KotlinPlatformType.js ||
        (platformType == KotlinPlatformType.wasm && !isWasmWasi)

private val KotlinTarget.isWasmWasi: Boolean
    // A user-chosen name can contain "wasi" on either backend. Only fall back to
    // the naming convention when this KGP cannot tell us the Wasm backend.
    get() = safe {
        (this as? KotlinJsIrTarget)?.wasmTargetType?.let { it == KotlinWasmTargetType.WASI }
    } ?: name.contains("WASI", ignoreCase = true)

/**
 * Switches `.d.ts` output on. `false` for a target of the legacy (pre-IR) JS compiler
 * (`jsLegacy` of `js(BOTH)` on Kotlin < 1.9), which emits none.
 */
internal fun KotlinTarget.enableTypeScriptDefinitionsCompat(): Boolean {
    val target = safe { this as? KotlinJsIrTarget } ?: return false
    // KGP's `generateTypeScriptDefinitions()` is not idempotent: when the build script
    // already called it, a second call throws `DuplicateTaskException` (its validation
    // task exists). That failure means "already enabled", so it is ignored.
    safe { target.generateTypeScriptDefinitionsCaller() }
    return true
}

/** @see KotlinJsTargetDsl.generateTypeScriptDefinitions */
@Volatile
internal var hasGenerateTypeScriptDefinitions: Boolean = false

/** @see KotlinJsTargetDsl.generateTypeScriptDefinitions */
internal val generateTypeScriptDefinitionsCaller: (KotlinJsTargetDsl.() -> Unit) = run {
    val clazz = KotlinJsTargetDsl::class.java
    safe<Unit> {
        // `getMethod` is inheritance-aware (walks supertypes/superinterfaces)
        // and signature-strict via the implicit no-arg varargs binding —
        // exact name match, exactly zero parameters. `getDeclaredMethod`
        // would miss the method when KGP refactors it to a parent
        // interface; `methods.firstOrNull { startsWith(...) }` would
        // false-match `*$default` synthetics or future overloads.
        val method = clazz.getMethod("generateTypeScriptDefinitions")
        hasGenerateTypeScriptDefinitions = true
        return@run { method.invoke(this) }
    }
    return@run {}
}

/**
 * The local extension is authoritative, including when a root build shares it
 * explicitly. Implicit findProperty inheritance is deprecated and crosses projects.
 *
 * @see ApiValidationExtension
 */
internal fun Project.externalBcvCompat(): ExternalBcv? {
    val local = safe { extensions.findByType(ApiValidationExtension::class.java) }
    val bcv = local ?: safe { taskBcvExtensionCompat() }
    if (bcv != null) {
        val syncsTree = bcv.javaClass.classLoader.syncsWholeDumpDirCompat()
        if (local != null && path == ":" && syncsTree) {
            shareLegacyBcvSettings(bcv)
        }
        return ExternalBcv(
            enabled = !bcv.validationDisabled && name !in bcv.ignoredProjects,
            dumpDirectory = bcv.apiDumpDirectoryCompat,
            syncsTree = syncsTree,
        )
    }
    return legacyBcvSettings() ?: if ("apiCheck" in tasks.names) inheritedBcvCompat() else null
}

// Only these facts cross into selection. BCV types are absent in KGP-only builds.
internal class ExternalBcv(val enabled: Boolean, val dumpDirectory: String, val syncsTree: Boolean)

/**
 * BCV binds its extension to the local producer even when validation is off.
 * The KLIB switch and the absence of JVM sources can each disable a task
 * independently, so prefer that binding to guessing from task flags.
 * @see kotlinx.validation.BuildTaskBase
 * @see KotlinApiBuildTask
 */
private fun Project.taskBcvExtensionCompat(): ApiValidationExtension? {
    if ("apiCheck" !in tasks.names) return null
    val producer = tasks.withType(KotlinApiBuildTask::class.java).names.firstOrNull()
        ?: safe { tasks.withType(KotlinKlibAbiBuildTask::class.java).names.firstOrNull() }
    return producer?.let {
        val task = tasks.named(it).get()
        // The field moved from the JVM task to a shared superclass. Restrict
        // reflection to BCV's own type and fall back if it disappears.
        val binding = generateSequence<Class<*>>(task.javaClass) { type -> type.superclass }
            .filter { type -> type.name.startsWith("kotlinx.validation.") }
            .flatMap { type -> type.declaredFields.asSequence() }
            .singleOrNull { field -> field.type == ApiValidationExtension::class.java }
        binding?.isAccessible = true
        binding?.get(task) as? ApiValidationExtension
    }
}

/**
 * Root BCV configures JVM tasks locally. Follow the actual dump, since KLIB
 * validation has an independent switch. Legacy BCV also disables the JVM
 * dump without source dirs, so a shared extension takes precedence.
 * @see KotlinApiBuildTask
 */
private fun Project.inheritedBcvCompat(): ExternalBcv? {
    val targets = safe { tasks.withType(KotlinApiBuildTask::class.java).names }
        .orEmpty().filter { it.endsWith("ApiBuild") }
    val first = targets.firstOrNull() ?: return null
    // The dump declares one output in both generations. Sync owns a directory,
    // SyncFile owns one file. Multiple JVM targets add one directory per target.
    val dump = tasks.named(first.removeSuffix("Build") + "Dump").get()
    if (!dump.enabled && dump is Sync) {
        logger.warn(
            "$LIFECYCLE_TAG ${dump.path} is disabled. BCV before 0.15 can do this " +
                "when JVM sources are absent. Apply Fluxo at the BCV root too " +
                "to supply the module's actual opt-outs.",
        )
    }
    val output = dump.outputs.files.singleFile
    val targetDir = if (dump is Sync) output else output.parentFile
    val base = if (targets.size == 1) targetDir else targetDir.parentFile
    return ExternalBcv(
        enabled = dump.enabled,
        dumpDirectory = base.relativeTo(projectDir).invariantSeparatorsPath,
        syncsTree = dump is Sync,
    )
}

// KGP 2.5 (checked on 2.5.0-RC2) moves a binary's `.d.ts` out of its link task into a
// dedicated `KotlinJsDtsGenerationTask` (`<target><Binary>GenerateTypeScriptDefinitions`,
// output folder `typescript-definitions/`); the production library link then writes
// none, so collecting from the link alone finds nothing. The task is found by NAME from
// the link task (`compileProductionLibraryKotlinJs` → `jsProductionLibrary…`), because
// KGP exposes it only through an internal getter.
// Older KGP registers no such task, so the caller falls back to the link task.
private const val DTS_GENERATION_TASK_SUFFIX = "GenerateTypeScriptDefinitions"

/** @see org.jetbrains.kotlin.gradle.targets.js.typescript.KotlinJsDtsGenerationTask */
internal fun Project.dtsGenerationTaskCompat(
    linkTaskName: String,
    targetName: String,
): TaskProvider<Task>? {
    val binary = linkTaskName.removePrefix("compile")
        .removeSuffix("Kotlin" + targetName.replaceFirstChar { it.uppercaseChar() })
    val name = targetName + binary + DTS_GENERATION_TASK_SUFFIX
    if (name !in tasks.names) return null
    // The generator clears old declarations before running. A task with the same
    // name alone is insufficient proof that Kotlin owns its outputs.
    return tasks.named(name).also { generator ->
        generator.configure {
            val types = generateSequence<Class<*>>(javaClass) { it.superclass }
            check(types.any { it.name == DTS_TASK_CLASS }) {
                "Unexpected TypeScript generator $path of type ${javaClass.name}"
            }
        }
    }
}

private const val DTS_TASK_CLASS =
    "org.jetbrains.kotlin.gradle.targets.js.typescript.KotlinJsDtsGenerationTask"

// KGP-embedded ABI validation lookup (Kotlin 2.2+; @OptIn(ExperimentalAbiValidation::class)).
// Fully reflective: types and package paths drift across Kotlin
// versions, and consuming the typed `AbiValidationMultiplatformExtension`
// would create a hard compile-time bond to a still-experimental KGP
// surface. On any reflection failure we fail closed (not enabled) so a
// broken shim never spuriously fires the embedded pipeline.
//
// Known names KGP has used (or may use) for the extension. Add new
// keys here when KGP renames — and remove the old one only after the
// renamed key has shipped in every supported `kotlinLatest`. KGP 2.4.20+
// registers none of them (only the `kotlin.abiValidation` getter exists).
private val ABI_EXT_NAMES = arrayOf("abiValidation", "kotlinAbi")

private fun Any.findAbiExt(): Any? {
    val ea = this as? ExtensionAware ?: return null
    return ABI_EXT_NAMES.firstNotNullOfOrNull { ea.extensions.findByName(it) }
}

/**
 * The baseline directory of KGP-embedded ABI validation
 * (`kotlin { abiValidation { referenceDumpDir } }`), so embedded-mode `.d.ts`
 * baselines live next to KGP's own. Top-level since KGP 2.4; on `legacyDump`
 * only in 2.2/2.3 (still present, deprecated, in 2.4+). `null` = unreadable,
 * and the caller falls back to `api/`, KGP's default.
 *
 * KGP 2.4.20+ exposes `abiValidation` only as a getter on the `kotlin` extension,
 * not in its extension container, so a by-name lookup alone finds nothing there.
 *
 * @see org.jetbrains.kotlin.gradle.dsl.abi.AbiValidationExtension.referenceDumpDir
 * @see org.jetbrains.kotlin.gradle.dsl.abi.AbiValidationLegacyDumpExtension.referenceDumpDir
 */
internal val Project.kgpReferenceDumpDirCompat: DirectoryProperty?
    get() {
        val kotlin = extensions.findByName("kotlin") ?: return null
        val abi = kotlin.findAbiExt()
            ?: safe { kotlin.javaClass.getMethod("getAbiValidation").invoke(kotlin) }
            ?: return null
        return abi.referenceDumpDirOrNull()
            ?: safe { abi.javaClass.getMethod("getLegacyDump").invoke(abi) }
                ?.referenceDumpDirOrNull()
    }

private fun Any.referenceDumpDirOrNull(): DirectoryProperty? =
    safe { javaClass.getMethod("getReferenceDumpDir").invoke(this) as? DirectoryProperty }

/**
 * Whether the applied external BCV dumps with a directory `Sync` that deletes
 * every file in the dump dir it did not produce, which would erase `.d.ts`
 * baselines kept in their own subdirectories. BCV 0.14 does (it references
 * `org.gradle.api.tasks.Sync`); 0.15+ copies single files with
 * `kotlinx.validation.SyncFile`. Probing that class tests the behaviour itself,
 * with no version parsing. Unknown counts as `true`: refusing embedded mode
 * costs a layout switch, deleting baselines costs user data.
 */
private fun ClassLoader.syncsWholeDumpDirCompat(): Boolean = safe {
    loadClass("kotlinx.validation.SyncFile")
    false
} ?: true

/** The `enabled` flag of a KGP 2.2/2.3 `abiValidation` extension; `null` = no readable flag. */
private fun Any.readAbiEnabled(): Boolean? = safe {
    val getter = javaClass.methods.firstOrNull {
        it.name == "getEnabled" && it.parameterCount == 0
    }
    // An unset flag means "not enabled", never "unreadable".
    (getter?.invoke(this) as? org.gradle.api.provider.Property<*>)?.let { it.orNull == true }
}

// KGP 2.4+ creates these tasks when (and only when) the user activates
// `abiValidation` — plain `kotlin { abiValidation { } }` or `abiValidation()`.
// They prove nothing on older KGP: 2.3.x registers both in every KMP project,
// with or without `abiValidation` (2.2.21 registers neither), so they are read
// only when no `enabled` flag exists.
// Never add KGP 2.2's `checkLegacyAbi`/`updateLegacyAbi`/`dumpLegacyAbi`: 2.2.21
// registers them in every KMP project too.
private const val CHECK_KOTLIN_ABI_TASK = "checkKotlinAbi"
private const val UPDATE_KOTLIN_ABI_TASK = "updateKotlinAbi"

/**
 * True iff the user switched on KGP's embedded ABI validation, top-level or
 * on any target. Drives the embedded-mode trigger in [FluxoBcvTsPlugin].
 *
 * KGP 2.2/2.3: the extension's `enabled` flag decides. KGP 2.4+: that flag is
 * gone (its getter throws, so it reads as unreadable) and the tasks above decide.
 *
 * @see org.jetbrains.kotlin.gradle.dsl.abi.AbiValidationMultiplatformExtension
 * @see org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation
 */
internal fun Project.kgpAbiValidationEnabledCompat(): Boolean {
    val enabledFlags = extensions.findByName("kotlin")?.abiScopes()
        ?.mapNotNull { it.findAbiExt()?.readAbiEnabled() }
        .orEmpty()
    if (enabledFlags.isNotEmpty()) {
        return true in enabledFlags
    }
    // `tasks.names` is lazy (no task realization) and CC-safe.
    val taskNames = tasks.names
    return CHECK_KOTLIN_ABI_TASK in taskNames || UPDATE_KOTLIN_ABI_TASK in taskNames
}

/**
 * Scopes to probe for an ABI extension: the kotlin extension itself (top-level
 * `kotlin { abiValidation { } }`) plus every target (per-target
 * `kotlin { jvm { abiValidation { } } }` — KMP fanout shape).
 */
private fun Any.abiScopes(): List<Any> {
    val kotlinExt = this
    val scopes = mutableListOf(kotlinExt)
    safe<Unit> {
        val getTargets = kotlinExt.javaClass.methods.firstOrNull {
            it.name == "getTargets" && it.parameterCount == 0
        } ?: return@safe
        (getTargets.invoke(kotlinExt) as? Iterable<*>)?.forEach { tgt ->
            if (tgt != null) scopes.add(tgt)
        }
    }
    return scopes
}

// Reflective compat seams: swallow API-drift exceptions, propagate JVM
// errors. The narrow catch set is the contract; `Throwable` would absorb
// `OutOfMemoryError`, `StackOverflowError`, `VirtualMachineError`,
// `ThreadDeath`, `AssertionError` — none of which the compat layer can
// (or should) recover from.
//
// Gradle reports an Isolated Projects violation by throwing at the call, so one inside this
// block is swallowed and the build stays green. Only `checks/isolated/sweep` shows it.
//
// `inline` is preserved for the non-local-return flow in
// `generateTypeScriptDefinitionsCaller`; introducing a `@PublishedApi`
// internal logger or helper would leak into the plugin's BCV baseline
// (BCV 0.14 `nonPublicMarkers` applies at class scope, not method scope).
internal inline fun <R> safe(body: () -> R): R? = try {
    body()
} catch (_: LinkageError) {
    null
} catch (_: ReflectiveOperationException) {
    null
} catch (_: RuntimeException) {
    null
}
