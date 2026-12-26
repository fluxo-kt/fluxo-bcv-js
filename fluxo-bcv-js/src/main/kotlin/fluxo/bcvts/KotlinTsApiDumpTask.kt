package fluxo.bcvts

import org.gradle.api.DefaultTask
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/**
 * Copies the built `.d.ts` dump over the committed baseline.
 *
 * A task class, not a `doLast { }` lambda: configuration cache stores task
 * lambdas as serialized lambdas, and restoring one reflects over EVERY method
 * signature of the capturing file class. Keep the two file properties
 * independent of optional BCV classes so an embedded-only build can reload
 * the dump task even if the configuration code gains a BCV signature.
 */
@DisableCachingByDefault(because = "Copies a single small file into the source tree")
internal abstract class KotlinTsApiDumpTask : DefaultTask() {

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val builtFile: RegularFileProperty

    @get:OutputFile
    abstract val referenceFile: RegularFileProperty

    @TaskAction
    fun dump() {
        val target = referenceFile.get().asFile
        val declaration = builtFile.get().asFile.readBytes()
        if (target.isFile && target.length() == declaration.size.toLong() &&
            target.readBytes().contentEquals(declaration)
        ) {
            didWork = false
            return
        }

        // Stage beside the baseline so the rename stays on one filesystem.
        // Overwrite-copy deletes the old file before the new write can fail.
        val staged = File.createTempFile(".fluxo-", ".tmp", target.parentFile).toPath()
        try {
            Files.write(staged, declaration)
            Files.move(staged, target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } catch (failure: AtomicMoveNotSupportedException) {
            throw IllegalStateException(
                "Cannot safely replace $target. Use a filesystem supporting atomic moves.",
                failure,
            )
        } finally {
            Files.deleteIfExists(staged)
        }
        logger.debug(" >> Copied API file: {}", target)
    }
}
