package ru.astrainteractive.klibs.rules.gradle.linter.task.gradle

import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import ru.astrainteractive.klibs.rules.core.unit.util.toUnitContext
import ru.astrainteractive.klibs.rules.gradle.linter.model.ArchitectureFinding
import ru.astrainteractive.klibs.rules.gradle.linter.util.describe
import ru.astrainteractive.klibs.rules.gradle.linter.util.isWarning
import ru.astrainteractive.klibs.rules.gradle.linter.util.toReportLine
import java.io.File

@DisableCachingByDefault(because = "The check is cheap next to the cost of storing a failing result")
internal abstract class ArchitectureCheckTask : ArchitectureTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val baseline: ConfigurableFileCollection

    @get:Input
    abstract val baselineTaskPath: Property<String>

    @get:OutputFile
    abstract val reportFile: RegularFileProperty

    @get:OutputFile
    abstract val policyReportFile: RegularFileProperty

    private fun readBaseline(): Set<String> {
        return baseline.files
            .filter(File::isFile)
            .flatMap(File::readLines)
            .filter(String::isNotBlank)
            .toSet()
    }

    private fun failureMessage(findings: List<ArchitectureFinding>): String {
        return buildString {
            appendLine("Architecture check found ${findings.size} violation(s) in ${projectPath.get()}:")
            findings.forEach { finding -> appendLine("  ${finding.describe()}") }
            appendLine("Fix them, or suppress a Kotlin rule with @Suppress(\"RuleName\").")
            append("For findings without a Kotlin declaration, run ${baselineTaskPath.get()} ")
            append("to accept the current ones.")
        }
    }

    @TaskAction
    fun check() {
        val report = reportFile.get().asFile
        report.delete()
        val policy = unitContext.get().toUnitContext().policy.checks
        val policyReport = policyReportFile.get().asFile
        policyReport.parentFile.mkdirs()
        val policyText = buildString {
            policy.disabledRules.toSortedMap().forEach { (rule, reason) ->
                appendLine("SKIPPED $rule: $reason")
            }
            policy.allowedDependencies.toSortedMap().forEach { (target, reason) ->
                appendLine("ALLOWED ${projectPath.get()} -> $target: $reason")
            }
        }
        policyReport.writeText(policyText)
        val accepted = readBaseline()
        val findings = findFindings().filterNot { finding -> finding.baselineKey in accepted }
        report.parentFile.mkdirs()
        report.writeText(findings.joinToString(separator = "") { finding -> finding.toReportLine() + "\n" })
        val errors = findings.filterNot(ArchitectureFinding::isWarning)
        if (errors.isEmpty()) return
        throw GradleException(failureMessage(errors))
    }

    init {
        policyReportFile.convention(project.layout.buildDirectory.file("reports/architecture/policy.txt"))
    }
}
