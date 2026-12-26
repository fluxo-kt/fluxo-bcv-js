// Inspect the graph a consumer gets. A fixture dependency on the comparison
// would keep check green even if the plugin disconnected the entire target.
val jsOnly = plugins.hasPlugin("org.jetbrains.kotlin.js")
gradle.taskGraph.whenReady {
    if (hasTask(":check")) {
        fun requireCheck(path: String) {
            check(hasTask(path) && tasks.getByPath(path).enabled) {
                "Missing or disabled $path in :check. Restore the plugin's API check wiring."
            }
        }
        requireCheck(":apiCheck")
        requireCheck(":tsApiCheck")
        if (!jsOnly) requireCheck(":wasmTsApiCheck")
    }
}
