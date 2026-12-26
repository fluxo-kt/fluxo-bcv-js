package fluxo.bcvts

import kotlinx.validation.ApiValidationExtension
import org.gradle.api.Project
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters

// Before BCV had KLIB tasks, a JS-only module had no producer carrying
// the validation settings. Share values at build scope without retaining
// a Project or the mutable extension. No task needs a service instance.
private const val LEGACY_BCV = "fluxo.bcvts.legacyRootBcv"

internal interface LegacyBcvSettings : BuildService<LegacyBcvSettings.Parameters> {
    interface Parameters : BuildServiceParameters {
        val disabled: Property<Boolean>
        val ignoredProjects: SetProperty<String>
        val dumpDirectory: Property<String>
    }
}

/**
 * BCV 0.14 syncs a whole directory and deletes other files, including
 * per-target TypeScript baselines. Only allow embedded mode alongside
 * BCV when its single-file copier is available (0.15+). A missed upgrade
 * costs a layout switch, a false positive costs user data.
 * @see kotlinx.validation.SyncFile
 */
internal fun ApiValidationExtension.syncsWholeDumpDirCompat(): Boolean = safe {
    javaClass.classLoader.loadClass("kotlinx.validation.SyncFile")
    false
} ?: true

/** Call on the root project, which Gradle evaluates before the modules that read this. */
internal fun Project.shareLegacyBcvSettings() {
    val bcv = localBcvExtensionCompat()?.takeIf { it.syncsWholeDumpDirCompat() } ?: return
    gradle.sharedServices.registerIfAbsent(LEGACY_BCV, LegacyBcvSettings::class.java) {
        parameters.disabled.set(bcv.validationDisabled)
        parameters.ignoredProjects.set(bcv.ignoredProjects)
        parameters.dumpDirectory.set(bcv.apiDumpDirectoryCompat)
    }
}

internal fun Project.legacyBcvSettings(): ExternalBcv? {
    val registration = gradle.sharedServices.registrations.findByName(LEGACY_BCV)
    val settings = registration?.parameters as? LegacyBcvSettings.Parameters ?: return null
    return ExternalBcv(
        enabled = !settings.disabled.get() && name !in settings.ignoredProjects.get(),
        dumpDirectory = settings.dumpDirectory.get(),
        syncsTree = true,
    )
}
