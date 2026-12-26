@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.structure.graph.structure

import org.junit.jupiter.api.Test
import ru.astrainteractive.klibs.rules.structure.unit.model.BuildUnit
import ru.astrainteractive.klibs.rules.structure.unit.model.StructureViolation
import java.io.File
import kotlin.test.assertEquals

internal class TechnologyDependencyTest {

    private fun unit(path: String, isEntryPoint: Boolean): BuildUnit {
        return BuildUnit(
            path = path,
            directory = File("/project"),
            isEntryPoint = isEntryPoint,
            isRoot = false,
            projectDependencies = setOf(
                ":modules:data:exposed",
                ":modules:data:dao",
                ":modules:cache:cache4k"
            )
        )
    }

    @Test
    fun GIVEN_feature_unit_depending_on_technology_units_WHEN_checked_THEN_reports_each() {
        val violations = TechnologyDependency().check(unit(":modules:gui:api", isEntryPoint = false))

        assertEquals(
            listOf(":modules:cache:cache4k", ":modules:data:exposed"),
            violations.map(StructureViolation::subject)
        )
        assertEquals(
            "Depend on storage contracts and platform-free core instead of the technology unit " +
                ":modules:cache:cache4k: only the entry point may depend on it.",
            violations.first().message
        )
    }

    @Test
    fun GIVEN_entry_point_or_unrelated_technology_dependency_WHEN_checked_THEN_applies_the_direction_table() {
        val entryPoint = TechnologyDependency().check(unit(":instances:bukkit", isEntryPoint = true))
        val technology = TechnologyDependency().check(unit(":modules:data:room", isEntryPoint = false))

        assertEquals(emptyList(), entryPoint)
        assertEquals(
            listOf(":modules:cache:cache4k", ":modules:data:exposed"),
            technology.map(StructureViolation::subject)
        )
    }

    @Test
    fun GIVEN_forbidden_non_technology_edge_WHEN_checked_THEN_leaves_it_to_its_own_rule() {
        val api = BuildUnit(
            ":feature:api",
            File("/project"),
            false,
            false,
            setOf(":feature:impl")
        )

        assertEquals(emptyList(), TechnologyDependency().check(api))
    }
}
