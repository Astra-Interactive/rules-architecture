@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.structure.graph.structure

import org.junit.jupiter.api.Test
import ru.astrainteractive.klibs.rules.core.unit.model.UnitContext
import ru.astrainteractive.klibs.rules.core.unit.model.UnitRole
import ru.astrainteractive.klibs.rules.core.unit.util.toAllowedDependencies
import ru.astrainteractive.klibs.rules.core.unit.util.toDisabledRules
import ru.astrainteractive.klibs.rules.structure.unit.model.BuildUnit
import java.io.File
import kotlin.test.assertEquals

internal class TechnologyApiDependencyDirectionTest {
    private fun contextOf(role: UnitRole): UnitContext {
        return UnitContext(
            kind = role.kind,
            platform = role.platform,
            host = role.host,
            publishedLibrary = false,
            technologyWords = emptySet(),
            compilations = emptyList(),
            disabledRules = role.checks.toDisabledRules(),
            allowedDependencies = role.checks.toAllowedDependencies()
        )
    }

    private fun appUnit(
        path: String,
        role: UnitRole,
        dependencies: Map<String, UnitRole>
    ): BuildUnit {
        return BuildUnit(
            path = path,
            directory = File("/unrelated/project-directory"),
            isEntryPoint = false,
            isRoot = false,
            projectDependencies = dependencies.keys,
            context = contextOf(role),
            dependencyContexts = dependencies.mapValues { (_, target) -> contextOf(target) }
        )
    }

    @Test
    fun GIVEN_technology_implementations_WHEN_depending_on_any_api_and_platform_free_core_THEN_accepts_them() {
        listOf("ktor", "exposed").forEach { technology ->
            assertEquals(
                emptyList(),
                UnitDependencyDirection.findForbidden(
                    BuildUnit(
                        path = ":modules:discord-ai:$technology",
                        directory = File("/project"),
                        isEntryPoint = false,
                        isRoot = false,
                        projectDependencies = setOf(
                            ":modules:discord-ai:api",
                            ":modules:other:api",
                            ":modules:data:dao",
                            ":modules:core:api"
                        )
                    )
                )
            )
        }
    }

    @Test
    fun GIVEN_technology_role_WHEN_depending_on_implementations_or_platform_core_THEN_rejects_each() {
        val technology = appUnit(
            ":modules:discord-ai:adapter",
            UnitRole.Technology(),
            mapOf(
                ":modules:discord-ai:impl" to UnitRole.Impl(),
                ":modules:discord-ai:platform" to UnitRole.Impl(platform = true),
                ":modules:discord-ai:technology" to UnitRole.Technology(),
                ":modules:core:bukkit" to UnitRole.Core(platform = true),
                ":modules:core:ui" to UnitRole.Core(),
                ":modules:discord-ai:fake" to UnitRole.Fake(),
                ":modules:discord-ai:entry" to UnitRole.EntryPoint()
            )
        )

        assertEquals(technology.projectDependencies.sorted(), UnitDependencyDirection.findForbidden(technology))
    }

    @Test
    fun GIVEN_api_role_WHEN_depending_on_sibling_technology_THEN_rejects_reverse_edge() {
        val api = appUnit(
            ":modules:discord-ai:exports",
            UnitRole.Api(),
            mapOf(":modules:discord-ai:adapter" to UnitRole.Technology())
        )

        assertEquals(listOf(":modules:discord-ai:adapter"), UnitDependencyDirection.findForbidden(api))
    }

    @Test
    fun GIVEN_technology_with_forbidden_dependency_WHEN_reported_THEN_explains_boundary() {
        val technology = appUnit(
            ":modules:discord-ai:adapter",
            UnitRole.Technology(),
            mapOf(":modules:other:exposed" to UnitRole.Technology())
        )

        assertEquals(
            "Drop :modules:other:exposed: a technology unit may depend only on api units and platform-free core.",
            UnitDependency().check(technology).single().message
        )
    }
}
