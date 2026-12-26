@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.structure.graph.structure

import org.junit.jupiter.api.Test
import ru.astrainteractive.klibs.rules.core.unit.model.UnitContext
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.structure.unit.model.BuildUnit
import java.io.File
import kotlin.test.assertEquals

internal class CorePlatformDependencyDirectionTest {
    @Test
    fun GIVEN_platform_core_dependencies_WHEN_checked_THEN_allows_non_ui_core_only() {
        val corePlatformContext = UnitContext(
            kind = UnitKind.CORE,
            platform = true,
            host = false,
            publishedLibrary = false,
            technologyWords = emptySet(),
            compilations = emptyList(),
            disabledRules = emptyMap(),
            allowedDependencies = emptyMap()
        )
        val coreApiContext = corePlatformContext.copy(platform = false)
        val coreUiContext = coreApiContext.copy(
            compilations = listOf(UnitContext.Compilation("jvm:main", emptyMap(), false, true, emptySet()))
        )
        val dependencies = mapOf(
            ":modules:core:api" to coreApiContext,
            ":modules:core:forge" to corePlatformContext,
            ":modules:core:ui" to coreUiContext,
            ":modules:gui:api" to UnitContext(UnitKind.API, false, emptySet(), emptyList()),
            ":modules:gui:bukkit" to UnitContext(
                UnitKind.IMPL,
                platform = true,
                host = false,
                publishedLibrary = false,
                technologyWords = emptySet(),
                compilations = emptyList(),
                disabledRules = emptyMap(),
                allowedDependencies = emptyMap()
            ),
            ":modules:data:dao" to UnitContext(UnitKind.API, false, emptySet(), emptyList())
        )
        val corePlatform = BuildUnit(
            path = ":modules:core:bukkit",
            directory = File("/project"),
            isEntryPoint = false,
            isRoot = false,
            projectDependencies = dependencies.keys,
            context = corePlatformContext,
            dependencyContexts = dependencies
        )

        assertEquals(
            listOf(
                ":modules:core:ui",
                ":modules:data:dao",
                ":modules:gui:api",
                ":modules:gui:bukkit"
            ),
            UnitDependencyDirection.findForbidden(corePlatform).sorted()
        )
    }
}
