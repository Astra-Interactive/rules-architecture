@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.konsist.check.direction.konsist

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.model.SourceTree
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import java.io.File
import kotlin.test.assertEquals

internal class KindImportDirectionImplementationTest {
    @Test
    fun GIVEN_implementation_WHEN_importing_a_helper_below_its_own_technology_package_THEN_accepts_it(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.feature.file/FileRepository.kt", "internal class FileRepository")
            .main("x.feature.file.cache/FileCache.kt", "internal class FileCache")
            .main("x.feature.file.table/FileTable.kt", "internal object FileTable")
            .main(
                "x.feature.file.cache/CacheReader.kt",
                """
                import x.feature.file.FileRepository
                import x.feature.file.table.FileTable

                internal class CacheReader
                """
            )
            .main(
                "x.feature.file/FileStore.kt",
                """
                import x.feature.file.cache.FileCache
                import x.feature.file.table.FileTable

                internal class FileStore
                """
            )
            .load(UnitKind.IMPL, rootPackage = "x.feature")

        assertEquals(emptyList(), KindImportDirection().check(sources).map(Violation::subject))
    }

    @Test
    fun GIVEN_implementation_WHEN_importing_another_technology_package_THEN_reports_it(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.feature.memory/MemoryRepository.kt", "internal class MemoryRepository")
            .main(
                "x.feature.file/FileRepository.kt",
                """
                import x.feature.memory.MemoryRepository

                internal class FileRepository
                """
            )
            .load(UnitKind.IMPL, rootPackage = "x.feature")

        assertEquals(
            listOf("x.feature.memory.MemoryRepository"),
            KindImportDirection().check(sources).map(Violation::subject)
        )
    }

    @Test
    fun GIVEN_same_technology_word_WHEN_implementation_imports_another_concept_THEN_reports_it(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.cell.file/FileCellRepository.kt", "internal class FileCellRepository")
            .main(
                "x.jail.file/FileJailRepository.kt",
                """
                import x.cell.file.FileCellRepository

                internal class FileJailRepository
                """
            )
            .load(UnitKind.IMPL, rootPackage = "x")

        assertEquals(
            listOf("x.cell.file.FileCellRepository"),
            KindImportDirection().check(sources).map(Violation::subject)
        )
    }

    @Test
    fun GIVEN_stub_WHEN_importing_an_implementation_of_a_technology_or_of_another_concept_THEN_reports_both(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.jail.file/FileJailRepository.kt", "internal class FileJailRepository")
            .main("x.cell.stub/StubCellRepository.kt", "internal class StubCellRepository")
            .main(
                "x.jail.stub/StubJailRepository.kt",
                """
                import x.cell.stub.StubCellRepository
                import x.jail.file.FileJailRepository

                internal class StubJailRepository
                """
            )
            .load(UnitKind.IMPL, rootPackage = "x")

        assertEquals(
            listOf("x.cell.stub.StubCellRepository", "x.jail.file.FileJailRepository"),
            KindImportDirection().check(sources).map(Violation::subject).sorted()
        )
    }

    @Test
    fun GIVEN_project_technology_word_WHEN_implementations_import_each_other_THEN_accepts_only_its_own_package(
        @TempDir
        directory: File
    ) {
        val vocabulary = SourceTree.NO_PROJECT_WORDS.copy(technologyWords = setOf("mongo"))
        val sources = SourceTree(directory)
            .main("x.feature.mongo.store/MongoStore.kt", "internal class MongoStore")
            .main("x.feature.file/FileRepository.kt", "internal class FileRepository")
            .main(
                "x.feature.mongo/MongoRepository.kt",
                """
                import x.feature.file.FileRepository
                import x.feature.mongo.store.MongoStore

                internal class MongoRepository
                """
            )
            .load(
                UnitKind.IMPL,
                rootPackage = "x.feature",
                vocabulary = vocabulary
            )

        assertEquals(
            listOf("x.feature.file.FileRepository"),
            KindImportDirection().check(sources).map(Violation::subject)
        )
    }

    @Test
    fun GIVEN_technology_unit_WHEN_implementation_imports_storage_and_another_concept_THEN_accepts_both(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.data.exposed.rating.table/RatingTable.kt", "internal object RatingTable")
            .main("x.data.exposed.rating.entity/RatingEntity.kt", "internal class RatingEntity")
            .main("x.data.exposed.database/RatingDatabase.kt", "internal class RatingDatabase")
            .main("x.data.exposed.cell/ExposedCellRepository.kt", "internal class ExposedCellRepository")
            .main(
                "x.data.exposed.rating/ExposedRatingRepository.kt",
                """
                import x.data.exposed.cell.ExposedCellRepository
                import x.data.exposed.database.RatingDatabase
                import x.data.exposed.rating.entity.RatingEntity
                import x.data.exposed.rating.table.RatingTable

                internal class ExposedRatingRepository
                """
            )
            .load(UnitKind.TECHNOLOGY, unitPath = ":data:exposed")

        assertEquals(emptyList(), KindImportDirection().check(sources).map(Violation::subject))
    }

    @Test
    fun GIVEN_core_platform_unit_WHEN_implementation_imports_another_concept_THEN_accepts_it(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.core.format/BukkitFormat.kt", "internal class BukkitFormat")
            .main(
                "x.core.item/BukkitItem.kt",
                """
                import x.core.format.BukkitFormat

                internal class BukkitItem
                """
            )
            .load(
                UnitKind.CORE,
                rootPackage = "x.core",
                unitPath = ":modules:core:bukkit",
                platform = true
            )

        assertEquals(emptyList(), KindImportDirection().check(sources).map(Violation::subject))
    }

    @Test
    fun GIVEN_context_unit_WHEN_implementation_imports_a_table_of_another_concept_THEN_reports_it(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.cell.table/CellTable.kt", "internal object CellTable")
            .main(
                "x.jail.stub/StubJailRepository.kt",
                """
                import x.cell.table.CellTable

                internal class StubJailRepository
                """
            )
            .load(UnitKind.IMPL, rootPackage = "x")

        assertEquals(
            listOf("x.cell.table.CellTable"),
            KindImportDirection().check(sources).map(Violation::subject)
        )
    }

    @Test
    fun GIVEN_router_implementation_in_a_context_unit_WHEN_importing_ui_and_implementations_THEN_accepts_only_ui(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.gui.rating.gui/RatingsGui.kt", "internal class RatingsGui")
            .main("x.gui.memory/MemoryCache.kt", "internal class MemoryCache")
            .main(
                "x.gui.router.file/FileGuiRouter.kt",
                """
                import x.gui.memory.MemoryCache
                import x.gui.rating.gui.RatingsGui

                internal class FileGuiRouter
                """
            )
            .load(UnitKind.IMPL, rootPackage = "x.gui")

        assertEquals(
            listOf("x.gui.memory.MemoryCache"),
            KindImportDirection().check(sources).map(Violation::subject)
        )
    }

    @Test
    fun GIVEN_implementation_importing_another_technology_WHEN_reported_THEN_message_names_the_own_technology(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.feature.memory/MemoryRepository.kt", "internal class MemoryRepository")
            .main(
                "x.feature.file/FileRepository.kt",
                "import x.feature.memory.MemoryRepository\n\ninternal class FileRepository"
            )
            .load(UnitKind.IMPL, rootPackage = "x.feature")

        assertEquals(
            "'file' must not import x.feature.memory.MemoryRepository from 'memory': an implementation kind " +
                "depends on model, contract, util, role only, and on the implementations of its own technology " +
                "package or unit.",
            KindImportDirection().check(sources).single().message
        )
    }
}
