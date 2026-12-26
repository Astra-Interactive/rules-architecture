@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.structure.graph.structure

import org.junit.jupiter.api.Test
import ru.astrainteractive.klibs.rules.structure.unit.model.BuildUnit
import ru.astrainteractive.klibs.rules.structure.unit.model.StructureViolation
import java.io.File
import kotlin.test.assertEquals

internal class UnitDependencyTest {

    private fun unit(path: String, isEntryPoint: Boolean, dependencies: Set<String>): BuildUnit {
        return BuildUnit(
            path = path,
            directory = File("/project"),
            isEntryPoint = isEntryPoint,
            isRoot = false,
            projectDependencies = dependencies
        )
    }

    @Test
    fun GIVEN_api_unit_depending_on_impl_WHEN_checked_THEN_reports_it() {
        val api = unit(
            ":jail:api",
            isEntryPoint = false,
            dependencies = setOf(
                ":economy:impl",
                ":economy:api",
                ":core"
            )
        )

        val violations = UnitDependency().check(api)

        assertEquals(listOf(":economy:impl"), violations.map(StructureViolation::subject))
        assertEquals(
            "An api unit never depends on an impl unit: depend on the api unit next to :economy:impl.",
            violations.single().message
        )
    }

    @Test
    fun GIVEN_impl_depending_on_impl_WHEN_checked_THEN_reports_it() {
        val context = unit(
            ":jail:impl",
            isEntryPoint = false,
            dependencies = setOf(":economy:impl", ":economy:api")
        )

        assertEquals(
            listOf("Only the entry point depends on :economy:impl: depend on the api unit next to it."),
            UnitDependency().check(context).map(StructureViolation::message)
        )
    }

    @Test
    fun GIVEN_entry_point_depending_on_impl_units_WHEN_checked_THEN_reports_nothing() {
        val entryPoint = unit(
            ":instances:bukkit",
            isEntryPoint = true,
            dependencies = setOf(":jail:impl", ":core")
        )

        assertEquals(emptyList(), UnitDependency().check(entryPoint))
    }

    @Test
    fun GIVEN_contract_unit_depending_on_api_and_core_WHEN_checked_THEN_uses_api_row() {
        val contract = unit(
            ":dictionary:contract",
            isEntryPoint = false,
            dependencies = setOf(
                ":core",
                ":shared:api",
                ":kernel:impl"
            )
        )

        assertEquals(
            listOf(":kernel:impl"),
            UnitDependency().check(contract).map(StructureViolation::subject)
        )
    }

    @Test
    fun GIVEN_units_depending_on_platform_units_WHEN_checked_THEN_only_core_platform_is_allowed() {
        val gui = unit(
            ":modules:gui:bukkit",
            isEntryPoint = false,
            dependencies = setOf(
                ":modules:core:bukkit",
                ":modules:gui:api",
                ":modules:event-bukkit",
                ":modules:menu:bukkit"
            )
        )

        assertEquals(
            listOf(":modules:event-bukkit", ":modules:menu:bukkit"),
            UnitDependency().check(gui).map(StructureViolation::subject)
        )
    }

    @Test
    fun GIVEN_core_unit_depending_on_a_feature_WHEN_checked_THEN_reports_it() {
        val core = unit(
            ":modules:core:bukkit",
            isEntryPoint = false,
            dependencies = setOf(":modules:core:api", ":modules:gui:api")
        )

        assertEquals(
            listOf("core depends on no feature unit: drop :modules:gui:api."),
            UnitDependency().check(core).map(StructureViolation::message)
        )
    }

    @Test
    fun GIVEN_api_depending_on_core_ui_WHEN_checked_THEN_reports_direction_table_message() {
        val api = unit(
            ":modules:gui:api",
            isEntryPoint = false,
            dependencies = setOf(":modules:core:ui")
        )

        assertEquals(
            listOf(
                "The dependency :modules:core:ui is not allowed for :modules:gui:api by the unit direction table: " +
                    "depend on an api unit or platform-free core instead."
            ),
            UnitDependency().check(api).map(StructureViolation::message)
        )
    }

    @Test
    fun GIVEN_fake_or_entrypoint_dependency_WHEN_reported_THEN_explains_the_boundary() {
        val entryPoint = unit(
            ":instances:jvm",
            isEntryPoint = true,
            dependencies = setOf(":feature:fake", ":instances:other")
        )

        assertEquals(
            listOf(
                "Drop the production dependency on :feature:fake: shared fakes are consumed only by tests.",
                "Drop :instances:other: nothing depends on an entry-point unit."
            ),
            UnitDependency().check(entryPoint).map(StructureViolation::message)
        )
    }

    @Test
    fun GIVEN_test_only_dependency_on_another_impl_WHEN_checked_THEN_reports_it_as_a_test_dependency() {
        val impl = BuildUnit(
            path = ":jail:impl",
            directory = File("/project"),
            isEntryPoint = false,
            isRoot = false,
            projectDependencies = setOf(":economy:api"),
            testProjectDependencies = setOf(":economy:impl", ":economy:fake", ":economy:api")
        )

        val violations = UnitDependency().check(impl)

        assertEquals(listOf(":economy:impl"), violations.map(StructureViolation::subject))
        assertEquals(
            "The test dependency :economy:impl is not allowed for :jail:impl: a test source set takes its " +
                "unit's dependency row plus shared fakes from a fake unit or testFixtures, so depend on an api " +
                "unit, platform-free core or a fake unit instead.",
            violations.single().message
        )
    }

    @Test
    fun GIVEN_test_only_dependency_on_a_fake_and_an_api_WHEN_checked_THEN_reports_nothing() {
        val impl = BuildUnit(
            path = ":jail:impl",
            directory = File("/project"),
            isEntryPoint = false,
            isRoot = false,
            projectDependencies = setOf(":economy:api"),
            testProjectDependencies = setOf(":economy:fake", ":jail:fake", ":core:api")
        )

        assertEquals(emptyList(), UnitDependency().check(impl))
    }

    @Test
    fun GIVEN_production_and_test_violations_WHEN_checked_THEN_reports_each_once_with_its_own_message() {
        val api = BuildUnit(
            path = ":jail:api",
            directory = File("/project"),
            isEntryPoint = false,
            isRoot = false,
            projectDependencies = setOf(":economy:impl"),
            testProjectDependencies = setOf(":economy:impl", ":other:impl")
        )

        val violations = UnitDependency().check(api)

        assertEquals(listOf(":economy:impl", ":other:impl"), violations.map(StructureViolation::subject))
        assertEquals(
            "An api unit never depends on an impl unit: depend on the api unit next to :economy:impl.",
            violations.first().message
        )
        assertEquals(
            "The test dependency :other:impl is not allowed for :jail:api: a test source set takes its " +
                "unit's dependency row plus shared fakes from a fake unit or testFixtures, so depend on an api " +
                "unit, platform-free core or a fake unit instead.",
            violations.last().message
        )
    }

    @Test
    fun GIVEN_test_dependency_on_an_entry_point_WHEN_checked_THEN_explains_the_entry_point_boundary() {
        val impl = BuildUnit(
            path = ":jail:impl",
            directory = File("/project"),
            isEntryPoint = false,
            isRoot = false,
            projectDependencies = emptySet(),
            testProjectDependencies = setOf(":instances:jvm")
        )

        assertEquals(
            listOf("Drop :instances:jvm: nothing depends on an entry-point unit."),
            UnitDependency().check(impl).map(StructureViolation::message)
        )
    }
}
