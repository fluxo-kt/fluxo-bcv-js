package fluxo.bcvts

import org.gradle.api.Task
import org.gradle.api.file.Directory
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskProvider

internal class FluxoBcvTsState(
    val singleTarget: Boolean,
    // Where baselines live; differs from `apiDumpDir` only in embedded mode
    // with a custom KGP `referenceDumpDir`.
    val referenceDumpDir: Provider<Directory>,
    val dirConfig: DirConfig,
    // COMMON shares this relative build path with BCV's directory sync.
    val apiDumpDir: String,
    val commonApiDump: TaskProvider<Task>,
    val commonApiCheck: TaskProvider<Task>,
)
