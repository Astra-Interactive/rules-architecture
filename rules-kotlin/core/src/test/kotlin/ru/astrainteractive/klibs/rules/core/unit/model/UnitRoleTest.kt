@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.core.unit.model

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal class UnitRoleTest {
    @Test
    fun GIVEN_all_role_variants_WHEN_created_THEN_keep_their_stable_kinds() {
        val roles = listOf(
            UnitRole.EntryPoint(),
            UnitRole.Api(),
            UnitRole.Impl(),
            UnitRole.Technology(),
            UnitRole.Ui(),
            UnitRole.Core(),
            UnitRole.Fake()
        )

        assertEquals(UnitKind.entries, roles.map(UnitRole::kind))
        roles.forEach { role ->
            assertFalse(role.platform)
            assertFalse(role.host)
            assertEquals(emptyMap(), role.checks.disabled)
        }
    }

    @Test
    fun GIVEN_platform_and_host_flags_WHEN_roles_created_THEN_preserves_flags_and_checks() {
        val checks = Checks(disabled = mapOf(RuleId.UNIT_DEPENDENCY to "migration"))
        val platformImpl = UnitRole.Impl(platform = true, checks = checks)
        val platformCore = UnitRole.Core(platform = true, checks = checks)
        val hostUi = UnitRole.Ui(host = true, checks = checks)

        assertTrue(platformImpl.platform)
        assertFalse(platformImpl.host)
        assertEquals(checks, platformImpl.checks)
        assertTrue(platformCore.platform)
        assertFalse(platformCore.host)
        assertTrue(hostUi.host)
        assertFalse(hostUi.platform)
    }
}
