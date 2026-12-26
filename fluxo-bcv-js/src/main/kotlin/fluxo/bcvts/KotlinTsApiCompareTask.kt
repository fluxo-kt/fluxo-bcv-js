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
        val diff = compareFiles(expectedFile, actualFile)
        // A formatter returning an empty diff must never turn drift into success.
        check(diff == null) {
            "API check failed for project $projectPath.\n$diff\n\n" +
                "Run $dumpTaskPath to accept intentional changes."
        }
        if (logger.isDebugEnabled) {
            logger.debug(" >> {} API check passed for project {}", actualFile.name, projectPath)
        }
    }

    private fun compareFiles(checkFile: File, builtFile: File): String? {
        val expected = checkFile.readBytes()
        val actual = builtFile.readBytes()
        if (expected.contentEquals(actual)) return null

        // A checkout can change LF to CRLF. lines() preserves a missing final newline.
        val checkLines = expected.toString(Charsets.UTF_8).lines()
        val builtLines = actual.toString(Charsets.UTF_8).lines()
        if (checkLines == builtLines) {
            return null
        }

        @Suppress("MagicNumber")
        val contextSize = 3
        val patch = DiffUtils.diff(checkLines, builtLines)
        val diff = UnifiedDiffUtils.generateUnifiedDiff(
            checkFile.toString(),
            builtFile.toString(),
            checkLines,
            patch,
            contextSize,
        )
        return diff.joinToString("\n")
    }
}
