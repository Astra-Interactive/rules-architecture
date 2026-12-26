package ru.astrainteractive.klibs.rules.gradle.linter.util

import ru.astrainteractive.klibs.rules.core.unit.model.RuleId
import ru.astrainteractive.klibs.rules.core.unit.model.UnitContext

internal fun UnitContext.withDisabledRules(rules: Collection<RuleId>, reason: String): UnitContext {
    val updated = buildMap {
        rules.forEach { rule -> put(rule.ruleName, reason) }
        putAll(disabledRules)
    }
    return copy(disabledRules = updated.toSortedMap())
}
