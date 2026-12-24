package ru.astrainteractive.klibs.rules.gradle.linter.task.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask
import ru.astrainteractive.klibs.rules.gradle.linter.model.ArchitectureFinding

@UntrackedTask(because = "It repeats the warnings of a check that is up to date")
internal abstract class ArchitectureWarningsTask : DefaultTask() {
    @get:Internal
    abstract val projectPath: Property<String>

    /**
     * Not an input: a dependency on the check would skip this finalizer when the check fails.
     */
    @get:Internal
    abstract val reportFile: RegularFileProperty

    @TaskAction
    fun printWarnings() {
        val report = reportFile.get().asFile
        if (!report.isFile) return
        val warnings = report.readLines()
            .filter { line -> line.startsWith(ArchitectureFinding.WARNING_MARK) }
            .map { line -> line.removePrefix(ArchitectureFinding.WARNING_MARK) }
        if (warnings.isEmpty()) return
        val heading = "Architecture check found ${warnings.size} warning(s) in ${projectPath.get()}, " +
            "they do not fail the build:"
        logger.warn(warnings.joinToString(separator = "\n", prefix = "$heading\n") { warning -> "  $warning" })
    }
}
