@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.konsist.check.direction.konsist

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.core.unit.model.ProductKind
import ru.astrainteractive.klibs.rules.core.unit.model.UnitContext
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.model.SourceTree
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import ru.astrainteractive.klibs.rules.konsist.check.placement.konsist.KindShape
import java.io.File
import kotlin.test.assertEquals

internal class PlatformImportLibraryTest {
    private fun libraryContext(kind: UnitKind): UnitContext {
        return UnitContext(
            kind = kind,
            productKind = ProductKind.PLATFORM_PLUGIN,
            publishedLibrary = false,
            technologyWords = LIBRARY_WORDS,
            compilations = emptyList()
        )
    }

    @Test
    fun GIVEN_context_unit_WHEN_domain_kinds_import_its_libraries_THEN_accepts_them(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.jail.jail.model/JailConfiguration.kt",
                """
                import com.charleskorn.kaml.YamlComment
                import net.kyori.adventure.text.TextReplacementConfig
                import ru.astrainteractive.klibs.mikro.extensions.serialization.DurationSerializer

                class JailConfiguration
                """
            )
            .main(
                "x.jail.jail.api/JailRepository.kt",
                "import ru.astrainteractive.klibs.kstorage.api.CachedKrate\n\ninterface JailRepository"
            )
            .main(
                "x.jail.jail.usecase/JailPlayerUseCase.kt",
                """
                import ru.astrainteractive.astralibs.server.bridge.PlatformServer
                import ru.astrainteractive.astralibs.server.player.OnlineKPlayer
                import ru.astrainteractive.klibs.mikro.core.coroutines.propagateCancellationException
                import ru.astrainteractive.klibs.mikro.core.dispatchers.KotlinDispatchers
                import ru.astrainteractive.klibs.mikro.core.logging.Logger

                class JailPlayerUseCase
                """
            )
            .load(
                UnitKind.CONTEXT,
                unitPath = ":jail",
                context = libraryContext(UnitKind.CONTEXT)
            )

        assertEquals(emptyList(), PlatformImport().check(sources).map(Violation::subject))
    }

    @Test
    fun GIVEN_platform_free_units_WHEN_any_file_imports_their_libraries_THEN_accepts_them(
        @TempDir
        directory: File
    ) {
        val tree = SourceTree(directory)
            .main(
                "x.jail.api.command/JailCommandRegistrar.kt",
                """
                import com.mojang.brigadier.arguments.StringArgumentType
                import com.mojang.brigadier.builder.LiteralArgumentBuilder
                import ru.astrainteractive.astralibs.command.api.registrar.CommandRegistrarContext

                class JailCommandRegistrar
                """
            )
            .main(
                "x.jail.api.di/JailModule.kt",
                """
                import com.charleskorn.kaml.Yaml
                import ru.astrainteractive.astralibs.lifecycle.Lifecycle

                class JailModule
                """
            )

        listOf(UnitKind.API, UnitKind.CORE_API).forEach { kind ->
            val sources = tree.load(
                kind,
                rootPackage = "x.jail.api",
                context = libraryContext(kind)
            )
            assertEquals(
                emptyList(),
                PlatformImport().check(sources).map(Violation::subject),
                kind.name
            )
        }
    }

    @Test
    fun GIVEN_unit_with_libraries_WHEN_model_imports_platform_orm_and_configured_technology_THEN_reports_only_those(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.jail.jail.model/Jail.kt",
                """
                import com.charleskorn.kaml.YamlComment
                import com.mongodb.client.MongoClient
                import org.bukkit.Location
                import org.jetbrains.exposed.sql.Table

                class Jail
                """
            )
            .load(
                UnitKind.CONTEXT,
                unitPath = ":jail",
                vocabulary = SourceTree.NO_PROJECT_WORDS.copy(technologyWords = setOf("mongodb")),
                context = libraryContext(UnitKind.CONTEXT)
            )

        assertEquals(
            listOf(
                "com.mongodb.client.MongoClient",
                "org.bukkit.Location",
                "org.jetbrains.exposed.sql.Table"
            ),
            PlatformImport().check(sources).map(Violation::subject).sorted()
        )
    }

    @Test
    fun GIVEN_package_named_after_a_library_WHEN_checked_THEN_it_stays_a_technology_package(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.jail.jail.model/Jail.kt", "class Jail")
            .main("x.jail.jail.kaml/KamlJailRepository.kt", "internal class KamlJailRepository")
            .main("x.jail.jail.cell/LooseCell.kt", "internal class LooseCell")
            .load(
                UnitKind.CONTEXT,
                unitPath = ":jail",
                context = libraryContext(UnitKind.CONTEXT)
            )

        assertEquals(listOf("LooseCell"), KindShape().check(sources).map(Violation::subject))
    }

    private companion object {
        val LIBRARY_WORDS = setOf(
            "adventure",
            "astralibs",
            "brigadier",
            "kaml",
            "klibs",
            "kstorage",
            "kyori",
            "mikro",
            "mojang",
            "mongodb"
        )
    }
}
