@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.core.unit.model

import org.junit.jupiter.api.Test
import ru.astrainteractive.klibs.rules.core.unit.util.toAllowedDependencies
import ru.astrainteractive.klibs.rules.core.unit.util.toDisabledRules
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

internal class ChecksTest {
    @Test
    fun GIVEN_mutable_inputs_WHEN_checks_created_THEN_normalized_maps_are_a_snapshot() {
        val disabled = mutableMapOf(RuleId.UNIT_DEPENDENCY to "legacy module")
        val allowed = mutableMapOf(UnitReference(":feature:impl") to "temporary migration")
        val checks = Checks(disabled, allowed)
        disabled.clear()
        allowed.clear()

        assertEquals(mapOf("UnitDependency" to "legacy module"), checks.toDisabledRules())
        assertEquals(mapOf(":feature:impl" to "temporary migration"), checks.toAllowedDependencies())
    }

    @Test
    fun GIVEN_invalid_reference_paths_WHEN_created_THEN_rejects_each_non_project_path() {
        listOf(
            "feature:impl",
            ":",
            ":feature::impl",
            ":feature:"
        ).forEach { path ->
            assertFailsWith<IllegalArgumentException>(path) { UnitReference(path) }
        }
    }

    @Test
    fun GIVEN_blank_reasons_WHEN_configured_THEN_rejects_each_exception() {
        assertFailsWith<IllegalArgumentException> {
            Checks(disabled = mapOf(RuleId.UNIT_DEPENDENCY to " "))
        }
        assertFailsWith<IllegalArgumentException> {
            Checks(allowedDependencies = mapOf(UnitReference(":feature:impl") to " "))
        }
    }

    private fun unitContext(
        kind: UnitKind = UnitKind.API,
        platform: Boolean = false,
        host: Boolean = false,
        disabledRules: Map<String, String> = emptyMap(),
        allowedDependencies: Map<String, String> = emptyMap()
    ): UnitContext {
        return UnitContext(
            kind = kind,
            platform = platform,
            host = host,
            publishedLibrary = false,
            technologyWords = emptySet(),
            compilations = emptyList(),
            disabledRules = disabledRules,
            allowedDependencies = allowedDependencies
        )
    }

    @Test
    fun GIVEN_invalid_unit_context_flags_WHEN_created_THEN_rejects_each() {
        assertFailsWith<IllegalArgumentException> { unitContext(kind = UnitKind.API, platform = true) }
        assertFailsWith<IllegalArgumentException> { unitContext(kind = UnitKind.IMPL, host = true) }
    }

    @Test
    fun GIVEN_invalid_unit_context_policies_WHEN_created_THEN_rejects_each() {
        val unknownRule = assertFailsWith<IllegalArgumentException> {
            unitContext(disabledRules = mapOf("MissingRule" to "migration"))
        }
        assertFailsWith<IllegalArgumentException> {
            unitContext(disabledRules = mapOf("UnitDependency" to " "))
        }
        listOf(
            "feature:impl",
            ":",
            ":feature::impl",
            ":feature:"
        ).forEach { invalid ->
            val error = assertFailsWith<IllegalArgumentException>(invalid) {
                unitContext(allowedDependencies = mapOf(invalid to "migration"))
            }
            assertEquals(true, error.message?.contains("Gradle project path"))
        }
        assertFailsWith<IllegalArgumentException> {
            unitContext(allowedDependencies = mapOf(":feature:impl" to " "))
        }
        assertEquals(true, unknownRule.message?.contains("Unknown rule"))
    }
}
