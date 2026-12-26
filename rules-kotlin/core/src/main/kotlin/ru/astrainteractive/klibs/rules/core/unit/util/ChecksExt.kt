package ru.astrainteractive.klibs.rules.core.unit.util

import ru.astrainteractive.klibs.rules.core.unit.model.Checks

public fun Checks.toDisabledRules(): Map<String, String> {
    return disabled.mapKeys { (rule, _) -> rule.ruleName }.toSortedMap()
}

public fun Checks.toAllowedDependencies(): Map<String, String> {
    return allowedDependencies.mapKeys { (reference, _) -> reference.path }.toSortedMap()
}
