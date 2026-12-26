package fluxo.bcvts

import org.gradle.api.Project
import org.gradle.api.tasks.TaskProvider
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrLink

private const val PRODUCTION_LINK_TASK_PREFIX = "compileProduction"
private const val LIBRARY_LINK_TASK_PREFIX = "${PRODUCTION_LINK_TASK_PREFIX}Library"

/**
 * Feeds [apiBuild] from the one Kotlin task that writes the target's declarations. A target
 * without a production binary gets no input, and [apiBuild] then fails with the way to add one.
 */
internal fun Project.collectDeclarations(
    targetName: String,
    apiBuild: TaskProvider<KotlinTsApiBuildTask>,
) {
    // By name, because KGP's own objects hide the answer: on Kotlin 2.2+ the target's
    // `binaries` read as empty from here and the link task's `mode` is a compile error on 2.3+.
    // Every supported KGP names the task `compile[<Compilation>]<Binary>Kotlin<Target>`,
    // leaving `main` out. So the prefix picks production binaries of `main`, never of
    // `test`, and the suffix picks this target. Reading `names` creates no task.
    val linkTasks = tasks.withType(KotlinJsIrLink::class.java)
    val candidates = linkTasks.names.filter {
        it.startsWith(PRODUCTION_LINK_TASK_PREFIX) &&
            it.endsWith("Kotlin$targetName", ignoreCase = true)
    }

    // Wire ONE link task: each extra one is a whole production link per `apiBuild`,
    // for declarations that are byte-identical (library vs executable, checked on
    // Kotlin 2.5.0-Beta1 for js `.d.ts` and wasmJs `.d.mts`). Library first: it is
    // the npm-facing contract if the two ever diverge. KGP names the binary kind
    // right after `compile` (`compileProductionLibraryKotlinJs`), which a target name
    // containing "Library" cannot fake; if that naming drifts, the rank falls back
    // to name order, which stays deterministic across machines.
    val linkTaskName = candidates.minWithOrNull(
        compareBy({ !it.startsWith(LIBRARY_LINK_TASK_PREFIX) }, { it }),
    )
    logger.info(
        "{} uses {} for {} target (candidates: {})",
        KTS_API,
        linkTaskName,
        targetName,
        candidates,
    )
    if (linkTaskName == null) return

    // The explicit `dependsOn` is required on both routes: a filtered tree alone did not
    // order the build after its producer (KGP 2.5.0-RC2).
    val dtsTask = dtsGenerationTaskCompat(linkTaskName, targetName)
    if (dtsTask != null) {
        // KGP 2.5+: the library link alone writes no declaration.
        val buildDir = layout.buildDirectory
        dtsTask.configure { doFirst(ClearPreviousDeclarations(buildDir)) }
        apiBuild.configure {
            // The task's only output folder. Preserve the directory itself. A filtered tree
            // loses the distinction between an empty API and a missing generator output.
            generatedDefinitions.setFrom(dtsTask)
            dependsOn(dtsTask)
        }
        return
    }

    val linkTask = linkTasks.named(linkTaskName)
    val linkOutput = files(linkTask.flatMap { it.destinationDirectory })
    val declarations = linkOutput.asFileTree.matching {
        SRC_EXTS.forEach { include("*$it") }
    }
    apiBuild.configure {
        generatedDefinitions.setFrom(declarations)
        dependsOn(linkTask)
    }
}
