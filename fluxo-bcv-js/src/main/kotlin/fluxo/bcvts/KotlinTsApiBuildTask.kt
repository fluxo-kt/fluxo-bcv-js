@file:Suppress("KDocUnresolvedReference", "KotlinConstantConditions")

package fluxo.bcvts

import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import org.gradle.work.NormalizeLineEndings

/**
 * Not a `Copy` task: it picks one declaration file and normalises its line endings and
 * trailing blank lines, so the same API gives the same baseline on every OS and Kotlin.
 *
 * @see kotlinx.validation.KotlinApiBuildTask
 * @see kotlinx.validation.configureApiTasks
 * @see kotlinx.validation.BinaryCompatibilityValidatorPlugin
 *
 * @see org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrLink
 * @see org.jetbrains.kotlin.gradle.targets.js.ir.SyncExecutableTask
 * @see org.jetbrains.kotlin.gradle.targets.js.typescript.TypeScriptValidationTask
 *
 * @see org.gradle.api.tasks.Copy
 */
@DisableCachingByDefault(because = "Not worth caching")
internal abstract class KotlinTsApiBuildTask : DefaultTask() {

    @get:InputFiles
    @get:NormalizeLineEndings
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val generatedDefinitions: ConfigurableFileCollection

    @get:OutputFile
    abstract val outputFile: RegularFileProperty

    init {
        // No 'group' to hide it from ./gradlew tasks.
        description =
            "Collects built Kotlin TS definitions as API for 'js'" +
            " compilations of ${project.path}. " +
            "Complementary task and shouldn't be called manually"
    }

    @TaskAction
    fun generate() {
        val files = generatedDefinitions.files
        if (files.isEmpty()) {
            val code = when {
                hasGenerateTypeScriptDefinitions -> ""
                else -> "and `generateTypeScriptDefinitions()`"
            }

            @Suppress("MaxLineLength")
            val message = "No generated Kotlin TS definitions found for $path! " +
                "$KTS_API verification is not possible. \n" +
                "Please, enable TS definitions with `binaries.library()` or " +
                "`binaries.executable()`$code. \n" +
                "More instructions at " +
                "https://kotlinlang.org/docs/whatsnew1820.html#opt-in-for-generation-of-typescript-definition-files"
            logger.error(message)
            return
        }
        // Sorted: a FileCollection's order follows the filesystem, so `first()` alone
        // could dump different files on different machines.
        val sorted = files.sortedBy { it.path }
        if (sorted.size > 1) {
            logger.error(
                "Ambiguous generated TS definitions for $path" +
                    ", taking the first by path:" +
                    " \n  ${sorted.joinToString("\n  ")}",
            )
        }

        // `\n` line endings, no trailing whitespace, exactly one final new line.
        val lines = sorted.first().readLines().map { it.trimEnd() }.dropLastWhile { it.isEmpty() }
        val outputFile = outputFile.get().asFile
        outputFile.writeText((lines + "").joinToString("\n"))
        logger.debug(" >> Saved API file: {}", outputFile)
    }
}
