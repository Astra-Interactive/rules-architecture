@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.gradle.linter.task.gradle

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.core.unit.model.UnitContext
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.gradle.fixture.IsolatedProjectsBuild
import ru.astrainteractive.klibs.rules.gradle.linter.util.findGraphViolations
import ru.astrainteractive.klibs.rules.structure.unit.model.BuildUnit
import java.io.File
import kotlin.test.assertEquals

class ArchitectureGraphTaskTest {
    private fun graphUnit(
        path: String,
        kind: UnitKind,
        dependencies: Set<String> = emptySet(),
        disabled: Map<String, String> = emptyMap(),
        published: Boolean = false
    ): BuildUnit {
        val context = UnitContext(
            kind = kind,
            platform = false,
            host = false,
            publishedLibrary = published,
            technologyWords = emptySet(),
            compilations = emptyList(),
            disabledRules = disabled,
            allowedDependencies = emptyMap()
        )
        return BuildUnit(
            path,
            File("/project"),
            kind == UnitKind.ENTRY_POINT,
            path == ":",
            dependencies,
            context = context
        )
    }

    @Test
    fun GIVEN_owner_disables_boundary_WHEN_graph_checked_THEN_other_owner_and_cycle_remain() {
        val root = graphUnit(":", UnitKind.IMPL)
        val a = graphUnit(
            ":a:impl",
            UnitKind.IMPL,
            setOf(":b:impl"),
            mapOf("UnitDependency" to "temporary migration", "UnitDependencyCycle" to "local request")
        )
        val b = graphUnit(
            ":b:impl",
            UnitKind.IMPL,
            setOf(":a:impl")
        )

        val violations = listOf(
            root,
            a,
            b
        ).findGraphViolations()
        val relevantRules = setOf("UnitDependencyCycle", "UnitDependency")

        assertEquals(
            listOf(":a:impl -> :b:impl -> :a:impl", ":a:impl"),
            violations.filter { violation -> violation.rule in relevantRules }
                .map { violation -> violation.subject }
        )
    }

    @Test
    fun GIVEN_root_disables_cycle_WHEN_graph_checked_THEN_boundary_still_reports() {
        val root = graphUnit(
            ":",
            UnitKind.IMPL,
            disabled = mapOf("UnitDependencyCycle" to "investigating graph migration")
        )
        val a = graphUnit(
            ":a:impl",
            UnitKind.IMPL,
            setOf(":b:impl")
        )
        val b = graphUnit(
            ":b:impl",
            UnitKind.IMPL,
            setOf(":a:impl")
        )

        val violations = listOf(
            root,
            a,
            b
        ).findGraphViolations()

        assertEquals(emptyList(), violations.filter { violation -> violation.rule == "UnitDependencyCycle" })
        assertEquals(2, violations.count { violation -> violation.rule == "UnitDependency" })
    }

    @Test
    fun GIVEN_one_owner_disables_entrypoint_graph_check_WHEN_checked_THEN_other_owner_still_reports() {
        val root = graphUnit(":", UnitKind.IMPL)
        val app = graphUnit(":app", UnitKind.ENTRY_POINT)
        val quiet = graphUnit(
            ":quiet:api",
            UnitKind.API,
            setOf(":app"),
            mapOf("EntryPointGraphDependency" to "legacy startup dependency")
        )
        val active = graphUnit(
            ":active:api",
            UnitKind.API,
            setOf(":app")
        )

        val subjects = listOf(
            root,
            app,
            quiet,
            active
        )
            .findGraphViolations()
            .filter { violation -> violation.rule == "EntryPointGraphDependency" }
            .map { violation -> violation.path }

        assertEquals(listOf(":active:api"), subjects)
    }

    @Test
    fun GIVEN_published_split_and_one_unit_disables_the_check_WHEN_graph_checked_THEN_other_unit_still_reports() {
        val root = graphUnit(":", UnitKind.IMPL)
        val api = graphUnit(
            ":lib:feature:api",
            UnitKind.API,
            published = true
        )
        val quiet = graphUnit(
            ":lib:feature:core",
            UnitKind.IMPL,
            disabled = mapOf("PublishedLibrarySplit" to "legacy split"),
            published = true
        )
        val active = graphUnit(
            ":lib:feature:bukkit",
            UnitKind.IMPL,
            published = true
        )

        val subjects = listOf(
            root,
            api,
            quiet,
            active
        )
            .findGraphViolations()
            .filter { violation -> violation.rule == "PublishedLibrarySplit" }
            .map { violation -> violation.subject }
            .sorted()

        assertEquals(listOf(":lib:feature:bukkit"), subjects)
    }

    @Test
    fun GIVEN_acyclic_unit_graph_WHEN_graph_checked_THEN_passes(
        @TempDir
        rootDirectory: File
    ) {
        val build = IsolatedProjectsBuild(rootDirectory)
            .online()
            .withRootBuildScript(JAVA_MODULE_SCRIPT)
            .withModule(name = "api", buildScript = JAVA_MODULE_SCRIPT)
            .withModule(name = "impl", buildScript = JAVA_MODULE_SCRIPT)

        build.run(":architectureGraphCheck")
    }

    @Test
    fun GIVEN_unit_depending_on_an_application_WHEN_graph_checked_THEN_reports_the_dependency(
        @TempDir
        rootDirectory: File
    ) {
        val appScript = """
            plugins {
                `java-library`
                application
                id("ru.astrainteractive.klibs.rules.gradle.linter")
            }
        """.trimIndent()
        val featureScript = """
            $JAVA_MODULE_SCRIPT

            dependencies { implementation(project(":app")) }
        """.trimIndent()
        val build = IsolatedProjectsBuild(rootDirectory)
            .online()
            .withRootBuildScript(JAVA_MODULE_SCRIPT)
            .withModule(name = "app", buildScript = appScript)
            .withModule(name = "feature", buildScript = featureScript)

        val result = build.runAndFail(":architectureGraphCheck")

        assertTrue(
            result.output.contains("Drop the dependency of :feature on the entry point :app"),
            result.output
        )
    }

    @Test
    fun GIVEN_unit_dependency_cycle_WHEN_graph_checked_THEN_reports_the_cycle(
        @TempDir
        rootDirectory: File
    ) {
        val aScript = """
            $JAVA_MODULE_SCRIPT

            dependencies { implementation(project(":b")) }
        """.trimIndent()
        val bScript = """
            $JAVA_MODULE_SCRIPT

            dependencies { implementation(project(":a")) }
        """.trimIndent()
        val build = IsolatedProjectsBuild(rootDirectory)
            .online()
            .withRootBuildScript(JAVA_MODULE_SCRIPT)
            .withModule(name = "a", buildScript = aScript)
            .withModule(name = "b", buildScript = bScript)

        val result = build.runAndFail(":architectureGraphCheck")

        assertTrue(result.output.contains(":a -> :b -> :a"), result.output)
    }

    @Test
    fun GIVEN_entrypoint_depending_on_a_custom_named_fake_unit_WHEN_checked_THEN_rejects_the_production_edge(
        @TempDir
        rootDirectory: File
    ) {
        val fake = """
            import ru.astrainteractive.klibs.rules.core.unit.model.UnitRole

            $JAVA_MODULE_SCRIPT

            linter { unit(UnitRole.Fake()) }
        """.trimIndent()
        val app = """
            $JAVA_MODULE_SCRIPT

            apply(plugin = "application")
            dependencies { implementation(project(":feature:helpers")) }
        """.trimIndent()
        val build = IsolatedProjectsBuild(rootDirectory)
            .online()
            .withRootBuildScript(JAVA_MODULE_SCRIPT)
            .withModule(name = "app", buildScript = app)
            .withModule(name = "feature:helpers", buildScript = fake)

        val result = build.runAndFail(":architectureGraphCheck")

        assertTrue(result.output.contains("shared fakes are consumed only by tests"), result.output)
    }

    @Test
    fun GIVEN_compose_core_units_on_non_ui_paths_WHEN_checked_THEN_blocks_api_and_allows_compose_core_to_core_ui(
        @TempDir
        rootDirectory: File
    ) {
        val coreComposeScript = """
            import ru.astrainteractive.klibs.rules.core.unit.model.UnitRole

            $KOTLIN_MODULE_SCRIPT

            linter { unit(UnitRole.Core()) }

            dependencies {
                implementation("org.jetbrains.compose.runtime:runtime:1.8.2")
            }
        """.trimIndent()
        val componentsScript = """
            $coreComposeScript

            dependencies {
                implementation(project(":core:ui"))
            }
        """.trimIndent()
        val featureApiScript = """
            import ru.astrainteractive.klibs.rules.core.unit.model.UnitRole

            $KOTLIN_MODULE_SCRIPT

            linter { unit(UnitRole.Api()) }

            dependencies {
                implementation(project(":design:tokens"))
            }
        """.trimIndent()
        val build = IsolatedProjectsBuild(rootDirectory)
            .online()
            .withRootBuildScript(JAVA_MODULE_SCRIPT)
            .withModule(name = "core:ui", buildScript = coreComposeScript)
            .withModule(name = "design:tokens", buildScript = coreComposeScript)
            .withModule(name = "design:components", buildScript = componentsScript)
            .withModule(name = "features:rating:api", buildScript = featureApiScript)

        build.run(":design:components:architectureCheck")
        val apiFailure = build.runAndFail(":features:rating:api:architectureCheck")
        val graphFailure = build.runAndFail(":architectureGraphCheck")

        assertTrue(apiFailure.output.contains(":design:tokens"), apiFailure.output)
        assertTrue(graphFailure.output.contains(":design:tokens"), graphFailure.output)
        assertTrue(!graphFailure.output.contains(":design:components"), graphFailure.output)
    }

    private companion object {
        val JAVA_MODULE_SCRIPT = """
            plugins {
                `java-library`
                id("ru.astrainteractive.klibs.rules.gradle.linter")
            }
        """.trimIndent()

        val KOTLIN_MODULE_SCRIPT = """
            plugins {
                id("org.jetbrains.kotlin.jvm")
                id("ru.astrainteractive.klibs.rules.gradle.linter")
            }
        """.trimIndent()
    }
}
