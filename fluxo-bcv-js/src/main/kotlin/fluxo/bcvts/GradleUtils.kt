/*
 * Contains code adapted from Kotlin/binary-compatibility-validator, changed for TypeScript.
 * Copyright 2016-2020 JetBrains s.r.o.
 * That code is under the Apache License 2.0, see NOTICE.
 */

package fluxo.bcvts

import org.gradle.api.Action
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.tasks.TaskContainer
import org.gradle.api.tasks.TaskProvider

internal inline fun <reified T : Task> Project.task(
    name: String,
    configuration: Action<T>,
): TaskProvider<T> = tasks.register(name, T::class.java, configuration)

internal fun TaskContainer.maybeRegister(
    name: String,
    configure: (Task.() -> Unit)? = null,
): TaskProvider<Task> {
    val provider = when {
        name in names -> named(name)
        else -> register(name)
    }
    configure?.let { provider.configure(it) }
    return provider
}
