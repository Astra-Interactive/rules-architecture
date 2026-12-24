@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.core.unit.model

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

internal class RuleIdTest {
    @Test
    fun GIVEN_every_rule_WHEN_levels_read_THEN_only_the_platform_import_is_a_warning() {
        val warnings = RuleId.entries.filter { rule -> rule.level == RuleId.Level.WARNING }

        assertEquals(listOf(RuleId.PLATFORM_IMPORT), warnings)
    }
}
