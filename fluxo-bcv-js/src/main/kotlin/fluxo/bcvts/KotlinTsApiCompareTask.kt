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

        val path = projectPath
        val actualFile = apiBuildFile

        val diff = compareFiles(expectedFile, actualFile)
        if (!diff.isNullOrBlank()) {
            error(
                listOf(
                    "API check failed for project $path.",
                    diff,
                    "",
                    "Run $dumpTaskPath to accept intentional changes.",
                ).joinToString("\n"),
            )
        } else if (logger.isDebugEnabled) {
            logger.debug(" >> {} API check passed for project {}", actualFile.name, path)
        }
    }

    private fun compareFiles(checkFile: File, builtFile: File): String? {
        val checkText = checkFile.readText()
        val builtText = builtFile.readText()

        // Don't compare full text because newlines on Windows & Linux/macOS are different
        val checkLines = checkText.lines()
        val builtLines = builtText.lines()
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
