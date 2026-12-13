package ru.astrainteractive.klibs.rules.gradle.linter.task.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import ru.astrainteractive.klibs.rules.core.unit.model.RuleId
import ru.astrainteractive.klibs.rules.core.unit.util.toUnitContext

/**
 * Writes the unit's own settings of the architecture detekt rules: its technology words, so that detekt and the
 * Konsist checks know the same words, and whether the inline `CancellationException` check is allowed, which it is
 * only when mikro-core is not in the project's version catalog. With mikro-core in the catalog the safe cast is
 * `tryCast`, so `TryCastOverSafeCast` is switched on and detekt's own `SafeCast`, which asks for `as?`, is off.
 */
@DisableCachingByDefault(because = "Writing a few lines is cheaper than caching them")
internal abstract class DetektSettingsTask : DefaultTask() {
    @get:Input
    abstract val technologyWords: SetProperty<String>

    @get:Input
    abstract val unitContext: Property<String>

    @get:Input
    abstract val inlineCancellationCheck: Property<Boolean>

    @get:OutputFile
    abstract val configFile: RegularFileProperty

    @get:OutputFile
    abstract val unitContextFile: RegularFileProperty

    @TaskAction
    fun write() {
        val contextFile = unitContextFile.get().asFile
        contextFile.parentFile.mkdirs()
        contextFile.writeText(unitContext.get())
        val contextPath = contextFile.absolutePath.replace("'", "''")
        val words = technologyWords.get().sorted().joinToString { word -> "'$word'" }
        val disabledDetektRules = unitContext.get()
            .toUnitContext().policy.checks.disabledRules.keys
            .filter { ruleName ->
                RuleId.entries.any { ruleId ->
                    ruleId.engine == RuleId.Engine.DETEKT && ruleId.ruleName == ruleName
                }
            }
            .toSet()
        val hasMikroCore = !inlineCancellationCheck.get()
        val content = buildString {
            if (hasMikroCore) {
                appendLine("style:")
                appendLine("  SafeCast:")
                appendLine("    active: false")
            }
            appendLine("architecture:")
            TECHNOLOGY_RULES.forEach { rule ->
                appendLine("  $rule:")
                appendLine("    technologyWords: [ $words ]")
                appendLine("    unitContextFile: '$contextPath'")
                if (rule in disabledDetektRules) appendLine("    active: false")
            }
            if (hasMikroCore || TRY_CAST_RULE in disabledDetektRules) {
                appendLine("  $TRY_CAST_RULE:")
                if (hasMikroCore) appendLine("    mikroCore: true")
                if (TRY_CAST_RULE in disabledDetektRules) appendLine("    active: false")
            }
            appendLine("  RunCatchingCancellation:")
            appendLine("    inlineCancellationCheck: ${inlineCancellationCheck.get()}")
            if ("RunCatchingCancellation" in disabledDetektRules) appendLine("    active: false")
            disabledDetektRules
                .minus(TECHNOLOGY_RULES.toSet() + "RunCatchingCancellation" + TRY_CAST_RULE)
                .sorted()
                .forEach { ruleName ->
                    appendLine("  $ruleName:")
                    appendLine("    active: false")
                }
        }
        val file = configFile.get().asFile
        file.parentFile.mkdirs()
        file.writeText(content)
    }

    private companion object {
        const val TRY_CAST_RULE = "TryCastOverSafeCast"

        @JvmField
        val TECHNOLOGY_RULES = listOf(
            "BareIdentifier",
            "KindNameInPackage",
            "ModelInitShape",
            "RunBlockingOutsideBoundary"
        )
    }
}
