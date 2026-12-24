package ru.astrainteractive.klibs.rules.gradle.linter.util

import ru.astrainteractive.klibs.rules.core.unit.model.RuleId
import ru.astrainteractive.klibs.rules.gradle.linter.model.ArchitectureFinding

internal val ArchitectureFinding.isWarning: Boolean
    get() = RuleId.entries.any { ruleId -> ruleId.ruleName == rule && ruleId.level == RuleId.Level.WARNING }

internal fun ArchitectureFinding.describe(): String = "$path: $message [$rule]"

internal fun ArchitectureFinding.toReportLine(): String {
    return if (isWarning) ArchitectureFinding.WARNING_MARK + describe() else describe()
}

internal fun ArchitectureFinding.toLine(): String {
    return listOf(
        rule,
        path,
        subject,
        message
    ).joinToString(separator = ArchitectureFinding.FIELD_SEPARATOR)
}
