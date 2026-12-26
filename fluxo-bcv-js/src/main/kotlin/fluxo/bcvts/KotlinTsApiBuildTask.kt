@file:Suppress("KDocUnresolvedReference", "KotlinConstantConditions")

package fluxo.bcvts

import org.gradle.api.Action
import org.gradle.api.DefaultTask
import org.gradle.api.Task
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.Directory
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import org.gradle.work.NormalizeLineEndings
import java.io.File
import java.nio.charset.CharacterCodingException
import java.nio.file.Files

// Kotlin 2.5.0 leaves the previous declaration behind when the last export goes
// away or the module format changes. Clean only the dedicated generator's own
// declarations when it actually runs. A separate clean task would invalidate
// up-to-date outputs, and modifying the link directory could remove other files.
internal class ClearPreviousDeclarations(private val buildDir: Provider<Directory>) : Action<Task> {
    override fun execute(task: Task) {
        val directory = task.outputs.files.singleFile
        val root = buildDir.get().asFile.canonicalFile
        val expected = directory.name == "typescript-definitions" &&
            !Files.isSymbolicLink(directory.toPath()) &&
            directory.canonicalFile.parentFile.startsWith(root)
        check(expected) {
            "Unexpected declaration output for ${task.path}: $directory"
        }
        if (directory.exists()) {
            val outputs = checkNotNull(directory.listFiles()) { "Cannot read $directory" }
            for (file in outputs) {
                if (file.isFile && file.isDeclaration()) Files.delete(file.toPath())
            }
        }
    }
}

private fun File.isDeclaration(): Boolean = SRC_EXTS.any { name.endsWith(it) }

/**
 * Normalise the selected binary's declaration file, including its line endings and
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
        val files = generatedDefinitions.asFileTree.files
        // KGP's dedicated generator leaves an empty directory for a Kotlin module
        // with no JS exports. Writing zero bytes makes the last removal reviewable.
        if (files.isEmpty() && generatedDefinitions.files.singleOrNull()?.isDirectory == true) {
            // The staged file starts empty. Never truncate a linked output in place.
            outputFile.get().asFile.replaceDeclaration { }
            return
        }
        // Returning normally leaves a previous output available to both check and dump.
        check(files.isNotEmpty()) {
            val code = if (generateTypeScriptDefinitionsMethod == null) {
                ""
            } else {
                " and `generateTypeScriptDefinitions()`"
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
        check(files.size == 1 && files.single().isDeclaration()) {
            "Ambiguous generated TS definitions for $path. Expected one declaration file:" +
                "\n  ${files.sortedBy { it.path }.joinToString("\n  ")}"
        }

        val outputFile = outputFile.get().asFile
        val source = files.single()
        outputFile.replaceDeclaration { source.normalizeInto(it) }
        logger.debug(" >> Saved API file: {}", outputFile)
    }

    private fun File.normalizeInto(staged: File) {
        try {
            // The NIO reader reports malformed UTF-8. File.useLines replaces bad bytes
            // with U+FFFD, which would let apiDump commit a different declaration.
            Files.newBufferedReader(toPath()).useLines { lines ->
                staged.bufferedWriter().use { writeDeclarations(lines, it) }
            }
        } catch (failure: CharacterCodingException) {
            throw IllegalStateException("Invalid UTF-8 in $this. Regenerate this file.", failure)
        }
    }

    private fun writeDeclarations(lines: Sequence<String>, output: Appendable) {
        // Defer blank lines so trailing ones disappear without buffering the whole API.
        var blanks = 0
        for (raw in lines) {
            val line = raw.trimEnd()
            if (line.isEmpty()) {
                blanks++
                continue
            }
            repeat(blanks) { output.append('\n') }
            blanks = 0
            output.append(line).append('\n')
        }
    }
}
