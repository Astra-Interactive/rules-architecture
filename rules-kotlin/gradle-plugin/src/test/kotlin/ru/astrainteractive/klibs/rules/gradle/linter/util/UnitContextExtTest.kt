@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.gradle.linter.util

import org.junit.jupiter.api.Test
import ru.astrainteractive.klibs.rules.core.unit.model.RuleId
import ru.astrainteractive.klibs.rules.core.unit.model.UnitContext
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import kotlin.test.assertEquals

internal class UnitContextExtTest {

    @Test
    fun GIVEN_unit_disabling_a_rule_itself_WHEN_rules_are_disabled_THEN_keeps_its_reason_and_adds_the_rest() {
        val context = UnitContext(
            kind = UnitKind.IMPL,
            platform = false,
            host = false,
            publishedLibrary = false,
            technologyWords = emptySet(),
            compilations = emptyList(),
            disabledRules = mapOf("UnitDependency" to "own reason"),
            allowedDependencies = mapOf(":modules:offer:api" to "migration")
        )

        val disabled = context.withDisabledRules(
            listOf(RuleId.UNIT_DEPENDENCY, RuleId.API_UNIT_DEPENDENCY),
            "switch"
        )

        assertEquals(
            context.copy(
                disabledRules = mapOf("ApiUnitDependency" to "switch", "UnitDependency" to "own reason")
            ),
            disabled
        )
    }
}
