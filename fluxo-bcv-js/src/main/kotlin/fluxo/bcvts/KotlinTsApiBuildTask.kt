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
 * Require one declaration file per selected binary and normalise its line endings and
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
        description = "Collects generated TypeScript declarations for ${project.path}"
    }

    @TaskAction
    fun generate() {
        val files = generatedDefinitions.files
        // Returning normally leaves a previous output available to both check and dump.
        check(files.isNotEmpty()) {
            val code = when {
                hasGenerateTypeScriptDefinitions -> " and `generateTypeScriptDefinitions()`"
                else -> ""
            }

            @Suppress("MaxLineLength")
            "No generated Kotlin TS definitions found for $path! " +
                "$KTS_API verification is not possible. \n" +
                "Please, enable TS definitions with `binaries.library()` or " +
                "`binaries.executable()`$code. \n" +
                "More instructions at " +
                "https://kotlinlang.org/docs/whatsnew1820.html#opt-in-for-generation-of-typescript-definition-files"
        }
        // A path order cannot tell which declaration belongs to the published binary.
        check(files.size == 1) {
            "Ambiguous generated TS definitions for $path. Expected one declaration file:" +
                "\n  ${files.sortedBy { it.path }.joinToString("\n  ")}"
        }

        // `\n` line endings, no trailing whitespace, exactly one final new line.
        val lines = files.single().readLines().map { it.trimEnd() }.dropLastWhile { it.isEmpty() }
        val outputFile = outputFile.get().asFile
        outputFile.writeText((lines + "").joinToString("\n"))
        logger.debug(" >> Saved API file: {}", outputFile)
    }
}
