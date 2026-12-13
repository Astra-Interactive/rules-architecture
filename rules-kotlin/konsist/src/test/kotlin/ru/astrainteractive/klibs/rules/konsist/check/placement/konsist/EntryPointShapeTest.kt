@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.konsist.check.placement.konsist

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.model.SourceTree
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import ru.astrainteractive.klibs.rules.konsist.layout.model.Vocabulary
import java.io.File
import kotlin.test.assertEquals

internal class EntryPointShapeTest {

    @Test
    fun GIVEN_entry_point_with_feature_code_WHEN_checked_THEN_reports_each_file(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.bukkit/AstraRating.kt", "class AstraRating")
            .main("x.bukkit.di/RootModule.kt", "class RootModule")
            .main("x.bukkit.rating.command/RatingCommand.kt", "class RatingCommand")
            .main("x.bukkit.util/LocationExt.kt", "fun format() = Unit")
            .main("y.other/Outside.kt", "class Outside")
            .load(UnitKind.ENTRY_POINT, rootPackage = "x.bukkit")

        assertEquals(
            listOf(
                "LocationExt",
                "Outside",
                "RatingCommand"
            ),
            EntryPointShape().check(sources).map(Violation::subject).sorted()
        )
    }

    @Test
    fun GIVEN_platform_classes_outside_the_root_package_WHEN_checked_THEN_sends_them_to_the_root(
        @TempDir
        directory: File
    ) {
        val vocabulary = Vocabulary(
            entryPointWords = emptySet(),
            technologyWords = emptySet(),
            pluralConcepts = emptySet(),
            platformClasses = setOf("WatchFaceService"),
            extensionKinds = emptySet(),
            roleKinds = emptySet()
        )
        val sources = SourceTree(directory)
            .main("x.mobile/MainActivity.kt", "class MainActivity : ComponentActivity()")
            .main("x.mobile.application/App.kt", "class App : Application()")
            .main("x.mobile.work/PingWorker.kt", "class PingWorker(c: Context, p: P) : CoroutineWorker(c, p)")
            .main("x.mobile.face/Face.kt", "class Face : WatchFaceService()")
            .main("x.mobile.service/StatusNotificationFactory.kt", "class StatusNotificationFactory")
            .load(
                UnitKind.ENTRY_POINT,
                rootPackage = "x.mobile",
                vocabulary = vocabulary
            )

        val messages = EntryPointShape().check(sources).map { violation -> violation.message.substringBefore(':') }

        assertEquals(
            listOf(
                "Move App to the root package of the entry point",
                "Move Face to the root package of the entry point",
                "Move PingWorker to the root package of the entry point",
                "Move StatusNotificationFactory out of the entry point"
            ),
            messages.sorted()
        )
    }

    @Test
    fun GIVEN_horologist_tile_service_outside_the_root_WHEN_checked_THEN_sends_it_to_the_root(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.wear.tile/StatusesTileService.kt", "class StatusesTileService : SuspendingTileService()")
            .load(UnitKind.ENTRY_POINT, rootPackage = "x.wear")

        assertEquals(
            listOf("Move StatusesTileService to the root package of the entry point"),
            EntryPointShape().check(sources).map { violation -> violation.message.substringBefore(':') }
        )
    }

    @Test
    fun GIVEN_a_feature_kind_package_and_a_root_class_in_an_entry_point_WHEN_checked_THEN_reports_only_the_kind_package(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.mobile/MainFeature.kt", "class MainFeature")
            .main("x.mobile.rating.feature/RatingFeature.kt", "class RatingFeature")
            .load(UnitKind.ENTRY_POINT, rootPackage = "x.mobile")

        assertEquals(
            listOf(
                "Move RatingFeature out of the entry point: the entry point holds the classes the platform " +
                    "constructs, RootModule and the model and error kinds of its framework failure type, nothing " +
                    "else; the code goes to the unit of its sub-context or to core (arch-package.md, Units 1)."
            ),
            EntryPointShape().check(sources).map(Violation::message)
        )
    }

    @Test
    fun GIVEN_root_model_and_error_kinds_of_the_framework_failure_type_WHEN_checked_THEN_accepts_them(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.server/Application.kt", "class Application")
            .main("x.server.di/RootModule.kt", "class RootModule")
            .main("x.server.model/ServerFailure.kt", "sealed class ServerFailure")
            .main("x.server.error/ServerFailureHandler.kt", "class ServerFailureHandler")
            .load(UnitKind.ENTRY_POINT, rootPackage = "x.server")

        assertEquals(emptyList(), EntryPointShape().check(sources))
    }

    @Test
    fun GIVEN_model_and_error_kinds_inside_a_concept_or_below_the_kind_WHEN_checked_THEN_reports_them(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.server.rating.model/RatingModel.kt", "class RatingModel")
            .main("x.server.rating.error/RatingErrorHandler.kt", "class RatingErrorHandler")
            .main("x.server.model.nested/Nested.kt", "class Nested")
            .main("x.server.util/ServerExt.kt", "fun format() = Unit")
            .load(UnitKind.ENTRY_POINT, rootPackage = "x.server")

        assertEquals(
            listOf(
                "Nested",
                "RatingErrorHandler",
                "RatingModel",
                "ServerExt"
            ),
            EntryPointShape().check(sources).map(Violation::subject).sorted()
        )
    }
}
