/*
 * Contains code adapted from Kotlin/binary-compatibility-validator, changed for TypeScript.
 * Copyright 2016-2020 JetBrains s.r.o.
 * That code is under the Apache License 2.0, see NOTICE.
 */

@file:Suppress("KotlinConstantConditions")

package fluxo.bcvts

import com.github.difflib.DiffUtils
import com.github.difflib.UnifiedDiffUtils
import org.gradle.api.DefaultTask
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File
import java.nio.charset.CharacterCodingException

/**
 * A custom version of [kotlinx.validation.KotlinApiCompareTask].
 *
 * @see kotlinx.validation.KotlinApiCompareTask
 */
@CacheableTask
internal open class KotlinTsApiCompareTask : DefaultTask() {

    // Track even a missing path. @InputFile would reject it before our migration
    // hint, and testing existence at configuration misses a dump in this same build.
    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    lateinit var projectApiFile: File

    @InputFile
    @PathSensitive(PathSensitivity.RELATIVE)
    lateinit var apiBuildFile: File

    @OutputFile
    @Optional
    @Suppress("unused")
    val dummyOutputFile: File? = null

    private val projectPath = project.path

    private val dumpTaskPath = projectPath.removeSuffix(":") + ":apiDump"

    @TaskAction
    fun verify() {
        val expectedFile = projectApiFile
        check(expectedFile.isFile) {
            "Expected $KTS_API declaration '$expectedFile' does not exist.\n" +
                "Run $dumpTaskPath to generate the baseline.\n" +
                // Since 1.3.0 a project with both validators active defaults to
                // embedded mode, which reads baselines from a different place:
                // this error is where such an upgrade surfaces.
                "If both the external BCV plugin and KGP abiValidation are active, " +
                "check the selected layout. Embedded mode uses per-target directories in " +
                "KGP's referenceDumpDir. To keep the external layout use " +
                "`fluxoBcvTs { preferEmbedded.set(false) }`."
        }

        val actualFile = apiBuildFile
        val expected = expectedFile.readBytes()
        val actual = actualFile.readBytes()
        if (!expected.contentEquals(actual)) verifyLines(expected, actual)
        if (logger.isDebugEnabled) {
            logger.debug(" >> {} API check passed for project {}", actualFile.name, projectPath)
        }
    }

    private fun verifyLines(expected: ByteArray, actual: ByteArray) {
        // A checkout can change LF to CRLF. lines() preserves a missing final newline.
        val checkLines = projectApiFile.declarationLines(expected)
        val builtLines = apiBuildFile.declarationLines(actual)
        // The formatter explains drift. It cannot decide whether the check passes.
        check(checkLines == builtLines) {
            listOf(
                "API check failed for project $projectPath.",
                unifiedDiff(checkLines, builtLines),
                "",
                "Run $dumpTaskPath to accept intentional changes.",
            ).joinToString("\n")
        }
    }

    // Forgiving decoding can turn different bytes into identical replacement characters.
    private fun File.declarationLines(bytes: ByteArray): List<String> = try {
        bytes.decodeToString(throwOnInvalidSequence = true).lines()
    } catch (failure: CharacterCodingException) {
        throw IllegalStateException("Invalid UTF-8 in $this. Restore a valid declaration.", failure)
    }

    private fun unifiedDiff(checkLines: List<String>, builtLines: List<String>): String {
        @Suppress("MagicNumber")
        val contextSize = 3
        val patch = DiffUtils.diff(checkLines, builtLines)
        val diff = UnifiedDiffUtils.generateUnifiedDiff(
            projectApiFile.toString(),
            apiBuildFile.toString(),
            checkLines,
            patch,
            contextSize,
        )
        return diff.joinToString("\n")
    }
}
