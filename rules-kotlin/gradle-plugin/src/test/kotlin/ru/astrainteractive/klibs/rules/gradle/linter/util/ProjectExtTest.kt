@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.gradle.linter.util

import org.gradle.api.Project
import org.gradle.testfixtures.ProjectBuilder
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.core.unit.model.UnitContext
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.core.unit.util.toUnitContext
import ru.astrainteractive.klibs.rules.gradle.fixture.IsolatedProjectsBuild
import ru.astrainteractive.klibs.rules.gradle.linter.extension.model.LinterExtension
import java.io.File

internal class ProjectExtTest {
    private fun readContext(build: IsolatedProjectsBuild, module: String): UnitContext {
        val path = module.replace(':', '/')
        val encoded = build.file("$path/build/detekt/unit-context.txt").readText()
        return encoded.toUnitContext()
    }

    @Test
    fun GIVEN_jvm_test_associates_main_WHEN_context_read_THEN_compiled_sources_exclude_main(
        @TempDir
        rootDirectory: File
    ) {
        val project = ProjectBuilder.builder().withProjectDir(rootDirectory).build()
        project.pluginManager.apply("org.jetbrains.kotlin.jvm")
        val extension = project.objects.newInstance(LinterExtension::class.java)
        extension.technologyWords.set(emptySet())

        val context = project.readUnitContext(
            extension,
            resolveCompose = false
        )
        val main = context.compilations.single { compilation -> compilation.name.endsWith(":main") }
        val test = context.compilations.single { compilation -> compilation.name.endsWith(":test") }

        assertTrue("main" in main.sourceSets)
        assertTrue("main" in test.sourceSets)
        assertTrue("main" in main.compiledSourceSets)
        assertTrue("main" !in test.compiledSourceSets)
        assertTrue("test" in test.compiledSourceSets)
    }

    @Test
    fun GIVEN_kmp_test_association_and_explicit_shared_source_WHEN_context_read_THEN_only_owned_sources_compile(
        @TempDir
        rootDirectory: File
    ) {
        val project = ProjectBuilder.builder().withProjectDir(rootDirectory).build()
        project.pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        val kotlin = project.extensions.getByType(KotlinMultiplatformExtension::class.java)
        kotlin.jvm("desktop")
        val mainOnly = kotlin.sourceSets.create("mainOnly")
        val sharedWithTest = kotlin.sourceSets.create("sharedWithTest")
        kotlin.sourceSets.getByName("desktopMain").dependsOn(mainOnly)
        kotlin.sourceSets.getByName("desktopMain").dependsOn(sharedWithTest)
        kotlin.sourceSets.getByName("desktopTest").dependsOn(sharedWithTest)
        val extension = project.objects.newInstance(LinterExtension::class.java)
        extension.technologyWords.set(emptySet())

        val context = project.readUnitContext(
            extension,
            resolveCompose = false
        )
        val main = context.compilations.single { compilation -> compilation.name.endsWith(":desktop:main") }
        val test = context.compilations.single { compilation -> compilation.name.endsWith(":desktop:test") }

        assertTrue("mainOnly" in main.compiledSourceSets)
        assertTrue("sharedWithTest" in main.compiledSourceSets)
        assertTrue("mainOnly" in test.sourceSets)
        assertTrue("mainOnly" !in test.compiledSourceSets)
        assertTrue("sharedWithTest" in test.compiledSourceSets)
    }

    @Test
    fun GIVEN_unresolved_kmp_and_jvm_projects_WHEN_context_read_THEN_compose_follows_each_compilations_dependencies(
        @TempDir
        rootDirectory: File
    ) {
        val kmp = ProjectBuilder.builder().withProjectDir(File(rootDirectory, "kmp").apply(File::mkdirs)).build()
        kmp.pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        val kotlin = kmp.extensions.getByType(KotlinMultiplatformExtension::class.java)
        kotlin.jvm("desktop")
        kotlin.jvm("server")
        kotlin.sourceSets.getByName("desktopMain").dependencies {
            implementation("org.jetbrains.compose.runtime:runtime:1.8.2")
        }
        val kmpExt = kmp.objects.newInstance(LinterExtension::class.java)
        kmpExt.technologyWords.set(emptySet())

        val kmpContext = kmp.readUnitContext(kmpExt, resolveCompose = false)
        val desktopMain = kmpContext.compilations.single { compilation -> compilation.name.endsWith(":desktop:main") }
        val serverMain = kmpContext.compilations.single { compilation -> compilation.name.endsWith(":server:main") }

        assertEquals(true, desktopMain.compose)
        assertEquals(null, serverMain.compose)

        val jvm = ProjectBuilder.builder().withProjectDir(File(rootDirectory, "jvm").apply(File::mkdirs)).build()
        jvm.pluginManager.apply("org.jetbrains.kotlin.jvm")
        jvm.dependencies.add("testImplementation", "org.jetbrains.compose.runtime:runtime:1.8.2")
        val jvmExt = jvm.objects.newInstance(LinterExtension::class.java)
        jvmExt.technologyWords.set(emptySet())

        val jvmContext = jvm.readUnitContext(jvmExt, resolveCompose = false)
        val jvmMain = jvmContext.compilations.single { compilation -> compilation.name.endsWith(":main") }
        val jvmTest = jvmContext.compilations.single { compilation -> compilation.name.endsWith(":test") }

        assertEquals(null, jvmMain.compose)
        assertEquals(true, jvmTest.compose)
    }

    @Test
    fun GIVEN_android_builtin_kotlin_WHEN_context_read_THEN_includes_configured_production_variant_sources(
        @TempDir
        rootDirectory: File
    ) {
        val sdkDirectory = sequenceOf(
            System.getenv("ANDROID_HOME"),
            System.getenv("ANDROID_SDK_ROOT"),
            File(System.getProperty("user.home"), "Library/Android/sdk").absolutePath
        ).filterNotNull().map(::File).firstOrNull(File::isDirectory)
        assumeTrue(sdkDirectory != null, "Android SDK is required for AGP integration test")
        val script = """
            plugins {
                id("com.android.application")
                id("ru.astrainteractive.klibs.rules.gradle.linter")
            }

            android {
                namespace = "fixture.app"
                compileSdk = 36
                sourceSets.named("main") {
                    kotlin.directories.add("custom/main/kotlin")
                }
            }
            androidComponents.onVariants { variant ->
                if (variant.name == "debug") {
                    variant.sources.kotlin!!.addStaticSourceDirectory("custom/debug/kotlin")
                }
            }
        """.trimIndent()
        val build = IsolatedProjectsBuild(rootDirectory)
            .withRootBuildScript("")
            .withModule("instances:androidApp", script)
            .withSourceFile("local.properties", "sdk.dir=${sdkDirectory!!.absolutePath}")
            .withSourceFile("instances/androidApp/src/main/kotlin/Default.kt", "class Default")
            .withSourceFile("instances/androidApp/custom/main/kotlin/Custom.kt", "class Custom")
            .withSourceFile("instances/androidApp/custom/debug/kotlin/Debug.kt", "class Debug")
            .withSourceFile("instances/androidApp/src/test/kotlin/Excluded.kt", "class Excluded")

        build.run(":instances:androidApp:architectureDetektSettings")

        val roots = readContext(build, "instances:androidApp").compilations
            .filterNot(UnitContext.Compilation::test)
            .flatMap { compilation -> compilation.sourceSets.values.flatten() }
            .toSet()
        assertTrue(roots.any { directory -> directory.endsWith("/src/main/kotlin") })
        assertTrue(roots.any { directory -> directory.endsWith("/custom/main/kotlin") })
        assertTrue(roots.any { directory -> directory.endsWith("/custom/debug/kotlin") })
        assertTrue(roots.none { directory -> directory.endsWith("/src/test/kotlin") })
    }

    @Test
    fun GIVEN_custom_depends_on_and_test_source_sets_WHEN_read_THEN_preserves_declaration_and_consumers(
        @TempDir
        rootDirectory: File
    ) {
        val project = ProjectBuilder.builder().withProjectDir(rootDirectory).build()
        project.pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        val kotlin = project.extensions.getByType(KotlinMultiplatformExtension::class.java)
        kotlin.jvm("desktop")
        val shared = kotlin.sourceSets.create("sharedMain")
        kotlin.sourceSets.getByName("desktopMain").dependsOn(shared)
        val common = kotlin.sourceSets.getByName("commonMain")
        val test = kotlin.sourceSets.getByName("desktopTest")
        project.dependencies.add(shared.implementationConfigurationName, "androidx.core:core-ktx:1.0")
        project.dependencies.add(common.implementationConfigurationName, "androidx.core:core-splashscreen:1.0")
        project.dependencies.add(test.implementationConfigurationName, "androidx.core:core-ktx:1.0")

        val declarations = project.readUnitBuild(
            UnitContext(UnitKind.CORE, false, emptySet(), emptyList())
        ).externalDependencies

        val custom = declarations.single { declaration -> declaration.sourceSet == "sharedMain" }
        assertEquals("sharedMainImplementation", custom.configuration)
        assertEquals(true, custom.production)
        assertEquals(setOf("desktop"), custom.targetCompilations.map { use -> use.target }.toSet())
        assertEquals(setOf("main"), custom.targetCompilations.map { use -> use.compilation }.toSet())
        val commonDeclaration = declarations.single { declaration -> declaration.sourceSet == "commonMain" }
        assertEquals(true, commonDeclaration.production)
        assertEquals("commonMain", commonDeclaration.sourceSet)
        val testDeclaration = declarations.single { declaration -> declaration.sourceSet == "desktopTest" }
        assertEquals(false, testDeclaration.production)
        assertEquals(true, testDeclaration.test)
    }

    private fun unitKindScript(plugins: String): String {
        return """
            plugins {
                $plugins
                id("ru.astrainteractive.klibs.rules.gradle.linter")
            }

            tasks.register("reportUnitKind") {
                dependsOn("architectureDetektSettings")
            }
        """.trimIndent()
    }

    @Test
    fun GIVEN_conflicting_unit_roles_WHEN_configured_THEN_reports_both_declarations(
        @TempDir
        rootDirectory: File
    ) {
        val script = """
            import ru.astrainteractive.klibs.rules.core.unit.model.UnitRole

            $JAVA_MODULE_SCRIPT

            linter {
                unit(UnitRole.Api())
                unit(UnitRole.Impl())
            }
        """.trimIndent()
        val build = IsolatedProjectsBuild(rootDirectory)
            .withRootBuildScript("")
            .withModule(name = "modules:offer", buildScript = script)

        val result = build.runAndFail("help")

        assertTrue(result.output.contains("Conflicting linter unit roles: API and IMPL"), result.output)
    }

    @Test
    fun GIVEN_api_usecase_interface_WHEN_checked_twice_THEN_accepts_it_and_reuses_configuration_cache(
        @TempDir
        rootDirectory: File
    ) {
        val rootScript = """
            plugins {
                base
                id("ru.astrainteractive.klibs.rules.gradle.linter")
            }
        """.trimIndent()
        val apiScript = """
            import ru.astrainteractive.klibs.rules.core.unit.model.UnitRole

            $JAVA_MODULE_SCRIPT

            linter {
                unit(UnitRole.Api())
                unit(UnitRole.Api())
            }
        """.trimIndent()
        val build = IsolatedProjectsBuild(rootDirectory)
            .online()
            .withRootBuildScript(rootScript)
            .withModule(name = "modules:offer:api", buildScript = apiScript)
            .withSourceFile(
                "modules/offer/api/src/main/kotlin/x/offer/api/offer/usecase/BuyOfferUseCase.kt",
                """
                package x.offer.api.offer.usecase

                interface BuyOfferUseCase {
                    operator fun invoke()
                }
                """.trimIndent()
            )

        build.run(":modules:offer:api:architectureCheck")
        val second = build.run(":modules:offer:api:architectureCheck")

        assertTrue(second.output.contains("Reusing configuration cache"), second.output)
    }

    @Test
    fun GIVEN_entry_point_conventions_and_explicit_roles_WHEN_configured_THEN_explicit_roles_win(
        @TempDir
        rootDirectory: File
    ) {
        val inferred = unitKindScript("`java-library`")
        val explicitTechnology = inferred + """

            linter { unit(ru.astrainteractive.klibs.rules.core.unit.model.UnitRole.Technology()) }
        """.trimIndent()
        val explicitEntryPoint = inferred + """

            linter { unit(ru.astrainteractive.klibs.rules.core.unit.model.UnitRole.EntryPoint()) }
        """.trimIndent()
        val build = IsolatedProjectsBuild(rootDirectory)
            .withRootBuildScript("")
            .withModule(name = "instances:forge", buildScript = inferred)
            .withModule(name = "instances:neoforge", buildScript = inferred)
            .withModule(name = "instances:core:api", buildScript = inferred)
            .withModule(name = "instances:exposed", buildScript = explicitTechnology)
            .withModule(name = "exposed", buildScript = explicitEntryPoint)
            .withModule(name = "memory", buildScript = unitKindScript("application"))
        val modules = listOf(
            "instances:forge",
            "instances:neoforge",
            "instances:core:api",
            "instances:exposed",
            "exposed",
            "memory"
        )

        build.run(*modules.map { module -> ":$module:reportUnitKind" }.toTypedArray())

        assertEquals(
            listOf(
                "entry-point",
                "entry-point",
                "entry-point",
                "technology",
                "entry-point",
                "entry-point"
            ),
            modules.map { module -> readContext(build, module).kind.cliName }
        )
    }

    @Test
    fun GIVEN_units_named_and_built_by_convention_WHEN_configured_THEN_detects_their_kind(
        @TempDir
        rootDirectory: File
    ) {
        val build = IsolatedProjectsBuild(rootDirectory)
            .withRootBuildScript("")
            .withModule(name = "api", buildScript = unitKindScript("`java-library`"))
            .withModule(name = "contract", buildScript = unitKindScript("`java-library`"))
            .withModule(name = "server", buildScript = unitKindScript("application"))
            .withModule(name = "exposed", buildScript = unitKindScript("`java-library`"))
            .withModule(name = "memory", buildScript = unitKindScript("`java-library`"))
            .withModule(name = "jail", buildScript = unitKindScript("`java-library`"))
            .withModule(name = "gui:bukkit", buildScript = unitKindScript("`java-library`"))
            .withModule(name = "core:bukkit", buildScript = unitKindScript("`java-library`"))
            .withModule(name = "instances:bukkit", buildScript = unitKindScript("`java-library`"))
        val modules = listOf(
            "api",
            "contract",
            "server",
            "exposed",
            "memory",
            "jail",
            "gui:bukkit",
            "core:bukkit",
            "instances:bukkit"
        )

        build.run(*modules.map { module -> ":$module:reportUnitKind" }.toTypedArray())

        val detected = modules.map { module ->
            val context = readContext(build, module)
            "${context.kind.cliName}:${context.platform}"
        }
        assertEquals(
            listOf(
                "api:false",
                "api:false",
                "entry-point:false",
                "technology:false",
                "technology:false",
                "impl:false",
                "impl:true",
                "core:true",
                "entry-point:false"
            ),
            detected
        )
    }

    @Test
    fun GIVEN_kotlin_units_with_explicit_api_WHEN_configured_THEN_only_the_published_one_is_a_library(
        @TempDir
        rootDirectory: File
    ) {
        val explicitApi = """

            kotlin {
                explicitApi()
            }
        """.trimIndent()
        val kotlinPlugin = """id("org.jetbrains.kotlin.jvm")"""
        val build = IsolatedProjectsBuild(rootDirectory)
            .withRootBuildScript("")
            .withModule(
                name = "published",
                buildScript = unitKindScript("$kotlinPlugin; `maven-publish`") + explicitApi
            )
            .withModule(
                name = "jail",
                buildScript = unitKindScript(kotlinPlugin) + explicitApi
            )

        build.run(":published:reportUnitKind", ":jail:reportUnitKind")

        assertEquals("impl", readContext(build, "published").kind.cliName)
        assertEquals(true, readContext(build, "published").publishedLibrary)
        assertEquals(false, readContext(build, "jail").publishedLibrary)
        assertEquals("impl", readContext(build, "jail").kind.cliName)
    }

    @Test
    fun GIVEN_compose_dependencies_WHEN_context_read_THEN_uses_each_real_compilation(
        @TempDir
        rootDirectory: File
    ) {
        val jvm = unitKindScript("""id("org.jetbrains.kotlin.jvm")""")
        val multiplatform = unitKindScript("""id("org.jetbrains.kotlin.multiplatform")""") + """

            kotlin {
                jvm()
                sourceSets.commonMain.dependencies {
                    implementation("org.jetbrains.compose.runtime:runtime:1.8.2")
                }
            }
        """.trimIndent()
        val build = IsolatedProjectsBuild(rootDirectory)
            .online()
            .withRootBuildScript("")
            .withModule(
                name = "production",
                buildScript = jvm + """

                    dependencies { implementation("org.jetbrains.compose.runtime:runtime:1.8.2") }
                """.trimIndent()
            )
            .withModule(
                name = "testonly",
                buildScript = jvm + """

                    dependencies { testImplementation("org.jetbrains.compose.runtime:runtime:1.8.2") }
                """.trimIndent()
            )
            .withModule(name = "multiplatform", buildScript = multiplatform)
            .withModule(name = "importonly", buildScript = jvm)
            .withSourceFile(
                "importonly/src/main/kotlin/Example.kt",
                "import androidx.compose.runtime.Composable\n@Composable fun Example() = Unit"
            )

        build.run(
            ":production:reportUnitKind",
            ":testonly:reportUnitKind",
            ":multiplatform:reportUnitKind",
            ":importonly:reportUnitKind"
        )

        val production = readContext(build, "production").compilations
        val testOnly = readContext(build, "testonly").compilations
        val common = readContext(build, "multiplatform").compilations
        assertTrue(production.all { compilation -> compilation.compose == true })
        val testOnlyProduction = testOnly.filterNot(UnitContext.Compilation::test)
        assertTrue(testOnlyProduction.none { compilation -> compilation.compose == true })
        assertTrue(testOnly.filter(UnitContext.Compilation::test).all { compilation -> compilation.compose == true })
        assertTrue(common.filterNot(UnitContext.Compilation::test).all { compilation -> compilation.compose == true })
        assertTrue(common.any { compilation -> "commonMain" in compilation.sourceSets })
        assertTrue(readContext(build, "importonly").compilations.none { compilation -> compilation.compose == true })
    }

    private fun siblingProjects(rootDirectory: File, vararg names: String): List<Project> {
        val root = ProjectBuilder.builder().withProjectDir(rootDirectory).build()
        return names.map { name ->
            val directory = File(rootDirectory, name).apply(File::mkdirs)
            ProjectBuilder.builder().withName(name).withParent(root).withProjectDir(directory).build()
        }
    }

    private fun Project.dependOn(configuration: String, other: Project) {
        dependencies.add(configuration, dependencies.project(mapOf("path" to other.path)))
    }

    @Test
    fun GIVEN_test_only_project_dependency_WHEN_read_THEN_it_is_a_test_edge_and_not_a_production_edge(
        @TempDir
        rootDirectory: File
    ) {
        val (impl, api, otherImpl) = siblingProjects(rootDirectory, "impl", "api", "other-impl")
        impl.pluginManager.apply("java-library")
        impl.dependOn("implementation", api)
        impl.dependOn("testImplementation", otherImpl)

        assertEquals(setOf(":api"), impl.productionProjectDependencies())
        assertEquals(setOf(":other-impl"), impl.testProjectDependencies())
    }

    @Test
    fun GIVEN_dependency_in_production_and_test_configurations_WHEN_read_THEN_it_stays_a_production_edge(
        @TempDir
        rootDirectory: File
    ) {
        val (impl, api) = siblingProjects(rootDirectory, "impl", "api")
        impl.pluginManager.apply("java-library")
        impl.dependOn("implementation", api)
        impl.dependOn("testImplementation", api)

        assertEquals(setOf(":api"), impl.productionProjectDependencies())
        assertEquals(emptySet<String>(), impl.testProjectDependencies())
    }

    @Test
    fun GIVEN_test_fixtures_and_plain_test_dependencies_WHEN_read_THEN_only_the_plain_one_is_a_test_edge(
        @TempDir
        rootDirectory: File
    ) {
        val (impl, fixtures, fake) = siblingProjects(rootDirectory, "impl", "fixtures", "fake")
        impl.pluginManager.apply("java-library")
        val fixturesNotation = impl.dependencies.testFixtures(
            impl.dependencies.project(mapOf("path" to fixtures.path))
        )
        impl.dependencies.add("testImplementation", fixturesNotation)
        impl.dependOn("testImplementation", fake)

        assertEquals(setOf(":fake"), impl.testProjectDependencies())
    }

    @Test
    fun GIVEN_unit_without_test_dependencies_WHEN_read_THEN_has_no_test_edges(
        @TempDir
        rootDirectory: File
    ) {
        val (impl, api) = siblingProjects(rootDirectory, "impl", "api")
        impl.pluginManager.apply("java-library")
        impl.dependOn("api", api)

        assertEquals(emptySet<String>(), impl.testProjectDependencies())
    }

    private companion object {
        val JAVA_MODULE_SCRIPT = """
            plugins {
                `java-library`
                id("ru.astrainteractive.klibs.rules.gradle.linter")
            }
        """.trimIndent()
    }
}
