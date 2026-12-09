@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.structure.graph.structure

import org.junit.jupiter.api.Test
import ru.astrainteractive.klibs.rules.core.unit.model.ProductKind
import ru.astrainteractive.klibs.rules.core.unit.model.UnitContext
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.structure.unit.model.BuildUnit
import ru.astrainteractive.klibs.rules.structure.unit.model.StructureViolation
import java.io.File
import kotlin.test.assertEquals

internal class PublishedLibrarySplitTest {
    private fun unit(path: String, published: Boolean): BuildUnit {
        return BuildUnit(
            path = path,
            directory = File("/project"),
            isEntryPoint = false,
            isRoot = path == ":",
            projectDependencies = emptySet(),
            isLibrary = published,
            context = UnitContext(
                if (path.endsWith(":impl")) UnitKind.IMPL else UnitKind.CONTEXT,
                ProductKind.APP,
                published,
                emptySet(),
                emptyList()
            )
        )
    }

    @Test
    fun GIVEN_published_units_with_api_and_impl_siblings_WHEN_checked_THEN_reports_each_unit_that_has_such_a_sibling() {
        val units = listOf(
            unit(":", false),
            unit(":lib:feature:api", true),
            unit(":lib:feature:impl", true),
            unit(":lib:feature:bukkit", true),
            unit(":lib:other:core", true),
            unit(":lib:other:impl", true)
        )

        val violations = PublishedLibrarySplit().check(units)

        assertEquals(
            listOf(
                ":lib:feature:api",
                ":lib:feature:bukkit",
                ":lib:feature:impl",
                ":lib:other:core"
            ),
            violations.map(StructureViolation::subject).sorted()
        )
        assertEquals(
            "Remove the api/impl split of :lib:feature:bukkit: a published library has no api/impl split; a " +
                "capability is a package in the unit of its platform scope, and a unit only when it brings " +
                "dependencies the others must not inherit (arch-package.md, Units 1).",
            violations.first { violation -> violation.subject == ":lib:feature:bukkit" }.message
        )
    }

    @Test
    fun GIVEN_published_library_without_a_split_or_an_unpublished_split_WHEN_checked_THEN_reports_nothing() {
        val units = listOf(
            unit(":", false),
            unit(":klibs:core", true),
            unit(":klibs:core-bukkit", true),
            unit(":plugin:gui:api", false),
            unit(":plugin:gui:impl", false),
            unit(":plugin:gui:bukkit", false),
            unit(":solo:api", true),
            unit(":solo:api:nested", true)
        )

        assertEquals(emptyList(), PublishedLibrarySplit().check(units))
    }

    @Test
    fun GIVEN_unit_without_context_but_marked_as_library_WHEN_checked_THEN_follows_the_library_flag() {
        val library = BuildUnit(
            path = ":lib:feature:core",
            directory = File("/project"),
            isEntryPoint = false,
            isRoot = false,
            projectDependencies = emptySet(),
            isLibrary = true
        )
        val api = BuildUnit(
            path = ":lib:feature:api",
            directory = File("/project"),
            isEntryPoint = false,
            isRoot = false,
            projectDependencies = emptySet()
        )

        assertEquals(
            listOf(":lib:feature:core"),
            PublishedLibrarySplit().check(listOf(library, api)).map(StructureViolation::subject)
        )
    }
}
