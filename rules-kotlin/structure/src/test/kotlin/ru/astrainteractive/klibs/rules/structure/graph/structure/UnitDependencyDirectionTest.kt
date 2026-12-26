@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.structure.graph.structure

import org.junit.jupiter.api.Test
import ru.astrainteractive.klibs.rules.core.unit.model.UnitContext
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.core.unit.model.UnitRole
import ru.astrainteractive.klibs.rules.core.unit.util.toAllowedDependencies
import ru.astrainteractive.klibs.rules.core.unit.util.toDisabledRules
import ru.astrainteractive.klibs.rules.structure.unit.model.BuildUnit
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

internal class UnitDependencyDirectionTest {
    private fun contextOf(
        role: UnitRole,
        published: Boolean = false,
        compose: Boolean = false
    ): UnitContext {
        val compilations = if (compose) {
            listOf(UnitContext.Compilation("jvm:main", emptyMap(), false, true, emptySet()))
        } else {
            emptyList()
        }
        return UnitContext(
            kind = role.kind,
            platform = role.platform,
            host = role.host,
            publishedLibrary = published,
            technologyWords = emptySet(),
            compilations = compilations,
            disabledRules = role.checks.toDisabledRules(),
            allowedDependencies = role.checks.toAllowedDependencies()
        )
    }

    private fun forbidden(
        path: String,
        dependencies: Set<String>,
        isEntryPoint: Boolean = false,
        isLibrary: Boolean = false
    ): List<String> {
        val unit = BuildUnit(
            path = path,
            directory = File("/project"),
            isEntryPoint = isEntryPoint,
            isRoot = false,
            projectDependencies = dependencies,
            isLibrary = isLibrary
        )
        return UnitDependencyDirection.findForbidden(unit)
    }

    private fun roleUnit(
        path: String,
        role: UnitRole,
        dependencies: Map<String, UnitRole>,
        published: Boolean = false,
        composeTargets: Set<String> = emptySet()
    ): BuildUnit {
        return BuildUnit(
            path = path,
            directory = File("/unrelated/project-directory"),
            isEntryPoint = role.kind == UnitKind.ENTRY_POINT,
            isRoot = false,
            projectDependencies = dependencies.keys,
            isLibrary = published,
            context = contextOf(role, published, path in composeTargets),
            dependencyContexts = dependencies.mapValues { (depPath, target) ->
                contextOf(target, false, depPath in composeTargets)
            }
        )
    }

    @Test
    fun GIVEN_local_ui_with_declared_sibling_impls_WHEN_checked_THEN_accepts_each_role_edge() {
        val ui = roleUnit(
            ":features:rating:ui",
            UnitRole.Ui(),
            mapOf(
                ":features:rating:impl" to UnitRole.Impl(),
                ":features:rating:resources" to UnitRole.Impl()
            )
        )

        assertEquals(emptyList(), UnitDependencyDirection.findForbidden(ui))
    }

    @Test
    fun GIVEN_local_ui_with_foreign_or_prefix_matched_impl_WHEN_checked_THEN_rejects_both() {
        val ui = roleUnit(
            ":features:rating:ui",
            UnitRole.Ui(),
            mapOf(
                ":features:ratingExtra:impl" to UnitRole.Impl(),
                ":features:towns:impl" to UnitRole.Impl()
            )
        )

        assertEquals(ui.projectDependencies.sorted(), UnitDependencyDirection.findForbidden(ui))
    }

    @Test
    fun GIVEN_sibling_path_with_wrong_target_role_WHEN_checked_THEN_rejects_the_edge() {
        val ui = roleUnit(
            ":features:rating:ui",
            UnitRole.Ui(),
            mapOf(":features:rating:impl" to UnitRole.Technology())
        )

        assertEquals(listOf(":features:rating:impl"), UnitDependencyDirection.findForbidden(ui))
    }

    @Test
    fun GIVEN_host_and_local_ui_WHEN_depending_on_other_feature_ui_THEN_only_host_accepts_it() {
        val dependencies = mapOf(":features:rating:ui" to UnitRole.Ui())
        val host = roleUnit(":root:ui", UnitRole.Ui(host = true), dependencies)
        val local = roleUnit(":root:ui", UnitRole.Ui(), dependencies)

        assertEquals(emptyList(), UnitDependencyDirection.findForbidden(host))
        assertEquals(listOf(":features:rating:ui"), UnitDependencyDirection.findForbidden(local))
    }

    @Test
    fun GIVEN_host_ui_WHEN_depending_on_foreign_impl_THEN_rejects_it() {
        val host = roleUnit(
            ":root:ui",
            UnitRole.Ui(host = true),
            mapOf(":features:rating:impl" to UnitRole.Impl())
        )

        assertEquals(listOf(":features:rating:impl"), UnitDependencyDirection.findForbidden(host))
        assertEquals(true, UnitDependency().check(host).single().message.contains("same immediate parent"))
    }

    @Test
    fun GIVEN_local_ui_with_foreign_ui_WHEN_reported_THEN_names_host_requirement() {
        val local = roleUnit(
            ":root:ui",
            UnitRole.Ui(),
            mapOf(":features:rating:ui" to UnitRole.Ui())
        )

        assertEquals(true, UnitDependency().check(local).single().message.contains("host = true"))
    }

    @Test
    fun GIVEN_core_and_feature_roles_WHEN_checked_THEN_core_is_inbound_only_and_allows_peer_core() {
        val core = roleUnit(
            ":services:core:common",
            UnitRole.Core(),
            mapOf(
                ":services:core:resources" to UnitRole.Core(),
                ":features:rating:api" to UnitRole.Api(),
                ":services:core:bukkit" to UnitRole.Core(platform = true),
                ":services:core:ui" to UnitRole.Core()
            )
        )
        val api = roleUnit(
            ":features:rating:api",
            UnitRole.Api(),
            mapOf(":services:core:common" to UnitRole.Core())
        )

        assertEquals(
            listOf(
                ":features:rating:api",
                ":services:core:bukkit",
                ":services:core:ui"
            ),
            UnitDependencyDirection.findForbidden(core)
        )
        assertEquals(emptyList(), UnitDependencyDirection.findForbidden(api))
    }

    @Test
    fun GIVEN_exact_dependency_exception_WHEN_checked_THEN_only_that_declared_edge_is_allowed() {
        val ui = roleUnit(
            ":features:rating:ui",
            UnitRole.Ui(),
            mapOf(
                ":features:towns:impl" to UnitRole.Impl(),
                ":features:status:impl" to UnitRole.Impl()
            )
        )
        val excepted = BuildUnit(
            path = ui.path,
            directory = ui.directory,
            isEntryPoint = false,
            isRoot = false,
            projectDependencies = ui.projectDependencies,
            context = ui.context!!.copy(
                allowedDependencies = mapOf(":features:towns:impl" to "temporary direct resource use")
            ),
            dependencyContexts = ui.dependencyContexts
        )

        assertEquals(listOf(":features:status:impl"), UnitDependencyDirection.findForbidden(excepted))
    }

    @Test
    fun GIVEN_host_ui_cycle_WHEN_checked_THEN_boundary_permission_does_not_hide_cycle() {
        val hostRole = UnitRole.Ui(host = true)
        val left = roleUnit(":root:ui", hostRole, mapOf(":feature:ui" to hostRole))
        val right = roleUnit(":feature:ui", hostRole, mapOf(":root:ui" to hostRole))

        assertEquals(emptyList(), UnitDependencyDirection.findForbidden(left))
        assertEquals(emptyList(), UnitDependencyDirection.findForbidden(right))
        assertEquals(
            listOf(":feature:ui -> :root:ui -> :feature:ui"),
            UnitDependencyCycle().check(listOf(left, right)).map { violation -> violation.subject }
        )
    }

    private fun BuildUnit.withAllowedDependency(target: String, reason: String): BuildUnit {
        return BuildUnit(
            path,
            directory,
            false,
            false,
            projectDependencies,
            context = context!!.copy(allowedDependencies = mapOf(target to reason)),
            dependencyContexts = dependencyContexts
        )
    }

    @Test
    fun GIVEN_invalid_dependency_exceptions_WHEN_checked_THEN_rejects_each() {
        val missingEdge = BuildUnit(
            ":features:rating:ui",
            File("/project"),
            false,
            false,
            emptySet(),
            context = contextOf(UnitRole.Ui()).copy(
                allowedDependencies = mapOf(":features:towns:impl" to "temporary migration")
            )
        )
        val fakeTarget = roleUnit(
            ":features:rating:ui",
            UnitRole.Ui(),
            mapOf(":features:towns:fake" to UnitRole.Fake())
        ).withAllowedDependency(":features:towns:fake", "test fixture")
        val entryTarget = roleUnit(
            ":feature:ui",
            UnitRole.Ui(),
            mapOf(":app" to UnitRole.EntryPoint())
        ).withAllowedDependency(":app", "legacy shortcut")
        val fakeSource = roleUnit(
            ":feature:fake",
            UnitRole.Fake(),
            mapOf(":other:api" to UnitRole.Api())
        ).withAllowedDependency(":other:api", "legacy fake use")

        listOf(
            missingEdge,
            fakeTarget,
            entryTarget,
            fakeSource
        ).forEach { unit ->
            assertFailsWith<IllegalArgumentException>(unit.path) { UnitDependencyDirection.findForbidden(unit) }
        }
    }

    @Test
    fun GIVEN_documented_unit_dependencies_WHEN_classified_THEN_accepts_only_allowed_targets() {
        val allowed = mapOf(
            ":instances:bukkit" to ":feature:event-bukkit",
            ":gui:bukkit" to ":core:bukkit",
            ":event-bukkit" to ":data:contract",
            ":gui:api" to ":data:dao",
            ":jail:impl" to ":economy:api",
            ":data:exposed" to ":data:contract",
            ":data:exposed" to ":other:api",
            ":data:dao" to ":core",
            ":core" to ":",
            ":core:bukkit" to ":core:api",
            ":core:ui" to ":core:api",
            ":dictionary:impl" to ":dictionary:contract",
            ":jail:fake" to ":jail:api"
        )

        allowed.forEach { (path, dependency) ->
            val dependencies = if (dependency == ":") emptySet() else setOf(dependency)
            assertEquals(
                emptyList(),
                forbidden(
                    path,
                    dependencies,
                    isEntryPoint = path == ":instances:bukkit"
                ),
                path
            )
        }
    }

    @Test
    fun GIVEN_dependencies_outside_the_direction_table_WHEN_classified_THEN_reports_each() {
        val disallowed = mapOf(
            ":gui:bukkit" to ":event-bukkit",
            ":event-bukkit" to ":gui:bukkit",
            ":gui:api" to ":core:bukkit",
            ":jail:impl" to ":event-bukkit",
            ":jail:impl" to ":core:bukkit",
            ":jail:impl" to ":core:ui",
            ":data:exposed" to ":other:room",
            ":core" to ":jail:api",
            ":core:bukkit" to ":jail:api",
            ":core:ui" to ":core:bukkit",
            ":payment:api" to ":core:ui",
            ":jail:fake" to ":economy:api"
        )

        disallowed.forEach { (path, dependency) ->
            assertEquals(listOf(dependency), forbidden(path, setOf(dependency)), "$path -> $dependency")
        }
    }

    @Test
    fun GIVEN_published_library_dependencies_WHEN_classified_THEN_accepts_non_core_but_keeps_core_inbound() {
        assertEquals(
            emptyList(),
            forbidden(":gradle-plugin", setOf(":detekt", ":structure"), isLibrary = true)
        )
        assertEquals(
            listOf(":gui:api"),
            forbidden(":core:api", setOf(":gui:api"), isLibrary = true)
        )
        assertEquals(
            listOf(":feature:fake"),
            forbidden(":published", setOf(":feature:fake"), isLibrary = true)
        )
        assertEquals(
            listOf(":instances:jvm"),
            forbidden(":published", setOf(":instances:jvm"), isLibrary = true)
        )
    }

    @Test
    fun GIVEN_platform_impl_and_technology_roles_WHEN_classified_THEN_only_platform_impl_accepts_platform_core() {
        val dependencies = mapOf(
            ":modules:service:api" to UnitRole.Api(),
            ":modules:data:dao" to UnitRole.Api(),
            ":modules:core:api" to UnitRole.Core(),
            ":modules:core:forge" to UnitRole.Core(platform = true)
        )
        val platformImpl = roleUnit(":modules:service:forge", UnitRole.Impl(platform = true), dependencies)
        val plainImpl = roleUnit(":modules:service:impl", UnitRole.Impl(), dependencies)
        val technology = roleUnit(":modules:service:exposed", UnitRole.Technology(), dependencies)

        assertEquals(emptyList(), UnitDependencyDirection.findForbidden(platformImpl))
        assertEquals(listOf(":modules:core:forge"), UnitDependencyDirection.findForbidden(plainImpl))
        assertEquals(listOf(":modules:core:forge"), UnitDependencyDirection.findForbidden(technology))
    }

    @Test
    fun GIVEN_design_system_split_into_units_WHEN_classified_THEN_accepts_acyclic_ui_dependencies() {
        val designSystemDependencies = mapOf(
            ":services:core:ui:common" to setOf(
                ":services:core:common",
                ":services:core:resources",
                ":services:core:ui:theme"
            ),
            ":services:core:ui:theme" to setOf(":services:core:common", ":services:core:resources"),
            ":services:core:ui:sheet" to setOf(
                ":services:core:common",
                ":services:core:resources",
                ":services:core:ui:theme"
            )
        )

        designSystemDependencies.forEach { (path, dependencies) ->
            assertEquals(emptyList(), forbidden(path, dependencies), path)
        }
        assertEquals(
            listOf(":features:rating:api"),
            forbidden(":services:core:ui:common", setOf(":features:rating:api"))
        )
    }

    @Test
    fun GIVEN_compose_core_units_on_custom_paths_WHEN_classified_THEN_ui_core_protection_uses_compose_flag() {
        val components = roleUnit(
            ":design:components",
            UnitRole.Core(),
            mapOf(
                ":design:tokens" to UnitRole.Core(),
                ":services:settings" to UnitRole.Core(),
                ":features:rating:api" to UnitRole.Api(),
                ":platform:bukkit" to UnitRole.Core(platform = true)
            ),
            composeTargets = setOf(":design:components", ":design:tokens")
        )
        val api = roleUnit(
            ":features:rating:api",
            UnitRole.Api(),
            mapOf(":design:tokens" to UnitRole.Core()),
            composeTargets = setOf(":design:tokens")
        )
        val ui = roleUnit(
            ":features:rating:ui",
            UnitRole.Ui(),
            mapOf(":design:tokens" to UnitRole.Core(), ":platform:bukkit" to UnitRole.Core(platform = true)),
            composeTargets = setOf(":design:tokens")
        )

        assertEquals(
            listOf(":features:rating:api", ":platform:bukkit"),
            UnitDependencyDirection.findForbidden(components)
        )
        assertEquals(listOf(":design:tokens"), UnitDependencyDirection.findForbidden(api))
        assertEquals(emptyList(), UnitDependencyDirection.findForbidden(ui))
    }

    @Test
    fun GIVEN_explicit_roles_on_custom_paths_WHEN_classified_THEN_uses_context_instead_of_names() {
        val unit = roleUnit(
            ":feature:exports",
            UnitRole.Api(),
            mapOf(":storage:adapter" to UnitRole.Technology())
        )

        assertEquals(listOf(":storage:adapter"), UnitDependencyDirection.findForbidden(unit))
        assertEquals(listOf(":storage:adapter"), ApiUnitDependency().check(unit).map { finding -> finding.subject })
        assertEquals(listOf(":storage:adapter"), TechnologyDependency().check(unit).map { finding -> finding.subject })
    }

    @Test
    fun GIVEN_production_dependency_on_shared_fakes_WHEN_entrypoint_checked_THEN_rejects_it() {
        assertEquals(
            listOf(":feature:fake"),
            forbidden(":instances:jvm", setOf(":feature:fake"), isEntryPoint = true)
        )
    }

    private fun forbiddenInTests(
        path: String,
        tests: Set<String>,
        production: Set<String> = emptySet(),
        isEntryPoint: Boolean = false,
        isLibrary: Boolean = false
    ): List<String> {
        val unit = BuildUnit(
            path = path,
            directory = File("/project"),
            isEntryPoint = isEntryPoint,
            isRoot = false,
            projectDependencies = production,
            isLibrary = isLibrary,
            testProjectDependencies = tests
        )
        return UnitDependencyDirection.findForbiddenInTests(unit)
    }

    @Test
    fun GIVEN_test_edges_for_each_role_WHEN_checked_THEN_allows_production_row_plus_fakes() {
        assertEquals(
            listOf(":features:towns:impl"),
            forbiddenInTests(":features:rating:impl", setOf(":features:towns:impl", ":features:towns:api"))
        )
        assertEquals(
            emptyList(),
            forbiddenInTests(
                ":features:rating:impl",
                setOf(
                    ":features:rating:api",
                    ":features:towns:api",
                    ":core:api",
                    ":features:rating:fake",
                    ":features:towns:fake"
                )
            )
        )
        assertEquals(
            emptyList(),
            forbiddenInTests(":features:rating:api", setOf(":features:towns:impl"), setOf(":features:towns:impl"))
        )
        assertEquals(
            listOf(":features:towns:api", ":features:towns:impl"),
            forbiddenInTests(
                ":features:rating:fake",
                setOf(
                    ":features:rating:api",
                    ":features:towns:fake",
                    ":features:towns:api",
                    ":features:towns:impl"
                )
            )
        )
        assertEquals(
            listOf(":instances:other"),
            forbiddenInTests(
                ":instances:jvm",
                setOf(":features:rating:fake", ":features:rating:impl", ":instances:other"),
                isEntryPoint = true
            )
        )
        assertEquals(
            emptyList(),
            forbiddenInTests(":published", setOf(":features:rating:fake", ":features:rating:impl"), isLibrary = true)
        )
        assertEquals(emptyList(), forbiddenInTests(":features:rating:impl", emptySet()))
    }

    @Test
    fun GIVEN_explicit_kinds_WHEN_test_edges_checked_THEN_uses_the_declared_dependency_kinds() {
        val context = UnitContext(UnitKind.IMPL, false, emptySet(), emptyList())
        val unit = BuildUnit(
            path = ":features:rating:impl",
            directory = File("/project"),
            isEntryPoint = false,
            isRoot = false,
            projectDependencies = emptySet(),
            context = context,
            dependencyContexts = mapOf(
                ":shared:harness" to context.copy(kind = UnitKind.FAKE),
                ":shared:storage" to context.copy(kind = UnitKind.TECHNOLOGY)
            ),
            testProjectDependencies = setOf(":shared:harness", ":shared:storage")
        )

        assertEquals(listOf(":shared:storage"), UnitDependencyDirection.findForbiddenInTests(unit))
    }
}
