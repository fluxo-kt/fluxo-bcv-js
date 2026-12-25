// These cells run no npm: the plugin's `.d.ts` tasks need only the link tasks, and the
// npm toolchain feeds only JS/Wasm test tasks, which these cells lack. Left on, the yarn
// installs (`KotlinNpmInstallTask`, the wasm `KotlinToolingSetupTask`) dominated warm CI
// lanes: yarn re-downloads its packages on each fresh runner, and two installs serialise
// on yarn's machine-wide mutex. `download = false` on the Node.js/Yarn specs stops KGP
// fetching both distributions while configuring (disabling their setup tasks does not),
// which keeps them out of the size-capped CI cache. Binaryen stays on:
// wasm executable linking runs it. The yarn-lock copy tasks (`LockCopyTask`) go too: the
// locks are never committed (AGENTS.md: kotlin-js-store), the store task would read a
// `yarn.lock` no install wrote, and they failed `check` with "Lock file was changed"
// after every Kotlin bump.
//
// Types are matched by name: a script applied with `apply(from = …)` does not see the
// Kotlin plugin's classes. A rename in Kotlin only brings the npm work back; it cannot
// turn a check off.
fun Any.isA(vararg types: String) =
    generateSequence<Class<*>>(javaClass) { it.superclass }.any { it.simpleName in types }

tasks.matching { it.isA("LockCopyTask", "KotlinNpmInstallTask", "KotlinToolingSetupTask") }
    .configureEach { enabled = false }
for (schema in extensions.extensionsSchema) {
    val spec = extensions.getByName(schema.name)
    if (spec.isA("BaseNodeJsEnvSpec", "BaseYarnRootEnvSpec")) {
        @Suppress("UNCHECKED_CAST")
        (spec.javaClass.getMethod("getDownload").invoke(spec) as Property<Boolean>).set(false)
    }
}
