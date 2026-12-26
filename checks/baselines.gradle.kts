// Both layouts can hold identical declarations. Check the files Gradle actually
// tracks on each side, since a task description can claim either path.
val expectedBaselines: Map<String, File> by extra
afterEvaluate {
    for ((target, baseline) in expectedBaselines) {
        val dump = tasks.named("${target}ApiDump").get()
        val compare = tasks.named("${target}ApiCheck").get()
        check(baseline in dump.outputs.files && baseline in compare.inputs.files) {
            "Expected ${dump.path} to write and ${compare.path} to read $baseline. " +
                "Dump outputs ${dump.outputs.files.files}, check inputs ${compare.inputs.files.files}"
        }
    }
}
