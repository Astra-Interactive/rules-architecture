@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.gradle.linter.extension.model

import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Test
import ru.astrainteractive.klibs.rules.core.unit.model.Checks
import ru.astrainteractive.klibs.rules.core.unit.model.RuleId
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.core.unit.model.UnitRole
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

internal class LinterExtensionTest {
    private fun createExtension(): LinterExtension {
        return ProjectBuilder.builder().build().objects.newInstance(LinterExtension::class.java)
    }

    @Test
    fun GIVEN_equivalent_roles_WHEN_declared_twice_THEN_compares_normalized_configuration() {
        val extension = createExtension()
        extension.unit(UnitRole.Ui(host = true))
        extension.unit(UnitRole.Ui(host = true))

        assertEquals(UnitKind.UI, extension.configuredUnitKind)
        assertTrue(extension.configuredHost)
    }

    @Test
    fun GIVEN_same_kind_different_flags_WHEN_declared_twice_THEN_rejects_conflict() {
        val extension = createExtension()
        extension.unit(UnitRole.Ui())
        assertFailsWith<IllegalArgumentException> {
            extension.unit(UnitRole.Ui(host = true))
        }
    }

    @Test
    fun GIVEN_different_roles_WHEN_declared_twice_THEN_rejects_conflict() {
        val extension = createExtension()
        extension.unit(UnitRole.Api())
        assertFailsWith<IllegalArgumentException> { extension.unit(UnitRole.Impl()) }
    }

    @Test
    fun GIVEN_mutable_checks_input_WHEN_caller_changes_map_THEN_keeps_snapshot() {
        val reasons = mutableMapOf(RuleId.UNIT_DEPENDENCY to "existing module")
        val extension = createExtension()
        extension.unit(UnitRole.Api(checks = Checks(disabled = reasons)))
        reasons.clear()

        assertEquals(mapOf("UnitDependency" to "existing module"), extension.configuredDisabledRules)
    }

    @Test
    fun GIVEN_empty_reason_WHEN_configured_THEN_fails_early() {
        assertFailsWith<IllegalArgumentException> { Checks(disabled = mapOf(RuleId.UNIT_DEPENDENCY to " ")) }
    }
}
