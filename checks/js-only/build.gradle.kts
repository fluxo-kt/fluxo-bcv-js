import java.io.DataInputStream
import java.lang.invoke.MethodType
import java.net.URLClassLoader
import java.util.zip.ZipFile

@Suppress("DSL_SCOPE_VIOLATION")
plugins {
    kotlin("js") version libs.versions.kotlinMin
    id("org.jetbrains.kotlinx.binary-compatibility-validator") version libs.versions.bcvMin
    id("io.github.fluxo-kt.binary-compatibility-validator-js") version libs.versions.fluxoBcvJs
    alias(libs.plugins.deps.guard)
}

kotlin {
    js(IR) {
        binaries.executable()
        nodejs()
    }
}

// Proves a consumer build script compiles against the plugin's extension on the
// Gradle floor. `convention-plugin/` proves the stricter case, compiled plugins.
fluxoBcvTs {
    wireToKgpAbi.set(false)
}

// Develocity 4.x DSL — see checks/latest/build.gradle.kts.
develocity {
    buildScan {
        termsOfUseUrl.set("https://gradle.com/help/legal-terms-of-use")
        termsOfUseAgree.set("yes")
        publishing.onlyIf { false }
    }
}

dependencyGuard {
    configuration("classpath")
}

// The plugin runs on the Kotlin stdlib embedded in the consumer's Gradle, but compiles
// against the building Gradle's much newer one, so a call the floor lacks compiles and
// then crashes the consumer; 1.1.0 shipped `kotlin.enums.EnumEntriesKt` that way. Running
// the plugin finds only the calls it happens to reach. This looks up every `kotlin.*`
// class, method and field the published jar links to in this Gradle's own stdlib.
val checkKotlinStdlibLinks = tasks.register("checkKotlinStdlibLinks") {
    group = "verification"
    description = "Checks that this Gradle's Kotlin stdlib has every member the plugin links to"
    val pluginJar = buildscript.configurations.getByName("classpath").incoming.files
        .filter { it.name.startsWith("fluxo-bcv-ts-") }
    val gradleLibs = File(gradle.gradleHomeDir, "lib")
    doLast {
        val stdlib = gradleLibs.listFiles { f -> f.name.startsWith("kotlin-stdlib") }.orEmpty()
        // No parent loader: only this Gradle's stdlib and the JDK may answer.
        URLClassLoader(stdlib.map { it.toURI().toURL() }.toTypedArray(), null).use { floor ->
            fun load(name: String): Class<*>? = try {
                Class.forName(name.replace('/', '.'), false, floor)
            } catch (_: ClassNotFoundException) {
                null
            }

            fun Class<*>.lineage(): Sequence<Class<*>> = sequenceOf(this) +
                (listOfNotNull(superclass) + interfaces).asSequence().flatMap { it.lineage() }

            fun Class<*>.has(name: String, descriptor: String) = lineage().any { c ->
                c.declaredMethods.any {
                    it.name == name && descriptor ==
                        MethodType.methodType(it.returnType, it.parameterTypes)
                            .toMethodDescriptorString()
                } || c.declaredFields.any {
                    it.name == name && "()$descriptor" ==
                        MethodType.methodType(it.type).toMethodDescriptorString()
                }
            } || name == "<init>" && declaredConstructors.any {
                descriptor == MethodType.methodType(Void.TYPE, it.parameterTypes)
                    .toMethodDescriptorString()
            }

            var links = 0
            val missing = sortedSetOf<String>()

            // The constant pool names everything a class can link to, method handles
            // included. Layout and tags: JVM spec 4.4.
            fun scan(classFile: DataInputStream) {
                classFile.skipBytes(8)
                val size = classFile.readUnsignedShort()
                val text = arrayOfNulls<String>(size)
                val refs = arrayOfNulls<Pair<Int, Int>>(size)
                val tags = IntArray(size)
                var i = 1
                while (i < size) {
                    tags[i] = classFile.readUnsignedByte()
                    when (tags[i]) {
                        1 -> text[i] = classFile.readUTF()
                        7, 8, 16, 19, 20 -> refs[i] = classFile.readUnsignedShort() to 0
                        3, 4 -> classFile.readInt()
                        // Long and double take two slots.
                        5, 6 -> classFile.readLong().also { i++ }
                        9, 10, 11, 12, 17, 18 ->
                            refs[i] = classFile.readUnsignedShort() to classFile.readUnsignedShort()
                        15 -> {
                            classFile.readUnsignedByte()
                            classFile.readUnsignedShort()
                        }
                        else -> error("Unknown constant pool tag ${tags[i]}")
                    }
                    i++
                }
                for (at in 1 until size) {
                    val isMember = tags[at] in 9..11
                    if (tags[at] != 7 && !isMember) continue
                    val (first, second) = refs[at]!!
                    // An array class is named by its descriptor.
                    val owner = text[if (isMember) refs[first]!!.first else first]!!
                        .trimStart('[').removeSurrounding("L", ";")
                    if (!owner.startsWith("kotlin/")) continue
                    links++
                    val type = load(owner)
                    if (type == null) {
                        missing += owner
                    } else if (isMember) {
                        val (name, descriptor) = refs[second]!!
                        if (!type.has(text[name]!!, text[descriptor]!!)) {
                            missing += "$owner.${text[name]}${text[descriptor]}"
                        }
                    }
                }
            }
            ZipFile(pluginJar.singleFile).use { zip ->
                zip.entries().asSequence().filter { it.name.endsWith(".class") }.forEach {
                    DataInputStream(zip.getInputStream(it).buffered()).use(::scan)
                }
            }
            // Zero links means the scan read the wrong jar, not that the plugin is clean.
            check(links > 0) { "No Kotlin stdlib links found in ${pluginJar.singleFile}" }
            check(missing.isEmpty()) {
                "The Kotlin stdlib in this Gradle lacks what the plugin calls:" +
                    missing.joinToString("") { "\n  $it" }
            }
            logger.lifecycle("Checked $links Kotlin stdlib links against ${stdlib.map { it.name }}")
        }
    }
}

// A green `check` must mean the `.d.ts` baselines were compared: name the plugin's
// tasks explicitly so a silently skipped target fails task-graph resolution
// ("Task with path '…' not found") instead of passing on nothing.
tasks.named("check") {
    dependsOn("tsApiCheck", checkKotlinStdlibLinks)
    dependsOn(gradle.includedBuild("convention-plugin").task(":compileKotlin"))
}
