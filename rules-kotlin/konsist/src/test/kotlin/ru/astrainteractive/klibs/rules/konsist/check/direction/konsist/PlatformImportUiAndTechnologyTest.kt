@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.konsist.check.direction.konsist

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.core.unit.model.UnitContext
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.model.SourceTree
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import java.io.File
import kotlin.test.assertEquals

internal class PlatformImportUiAndTechnologyTest {
    private fun SourceTree.withTechnologyImports(): SourceTree {
        return main(
            "x.jail.jail.model",
            "Jail.kt",
            "import com.mongodb.client.MongoClient\n\nclass Jail"
        )
            .main(
                "x.jail.jail.api",
                "JailRepository.kt",
                "import com.mongodb.client.*\n\ninterface JailRepository"
            )
            .main(
                "x.jail.jail.usecase",
                "JailPlayerUseCase.kt",
                "class JailPlayerUseCase(val client: com.mongodb.client.MongoClient)"
            )
            .main(
                "x.jail.jail.mongodb",
                "MongoJailRepository.kt",
                "import com.mongodb.client.MongoClient\n\ninternal class MongoJailRepository"
            )
            .main(
                "x.jail.jail.command",
                "JailCommand.kt",
                "import com.mongodb.client.MongoClient\n\ninternal class JailCommand"
            )
    }

    @Test
    fun GIVEN_project_technology_word_WHEN_domain_kinds_import_that_technology_THEN_reports_each(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .withTechnologyImports()
            .load(
                UnitKind.IMPL,
                unitPath = ":jail",
                vocabulary = SourceTree.NO_PROJECT_WORDS.copy(technologyWords = setOf("mongodb"))
            )

        assertEquals(
            listOf(
                "x/jail/jail/api/JailRepository.kt -> com.mongodb.client.*",
                "x/jail/jail/model/Jail.kt -> com.mongodb.client.MongoClient",
                "x/jail/jail/usecase/JailPlayerUseCase.kt -> com.mongodb.client.MongoClient",
            ),
            PlatformImport().check(sources)
                .map { violation -> "${violation.path.substringAfter("src/main/kotlin/")} -> ${violation.subject}" }
                .sorted()
        )
    }

    @Test
    fun GIVEN_no_technology_word_WHEN_domain_kinds_import_a_library_THEN_reports_nothing(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .withTechnologyImports()
            .load(UnitKind.IMPL, unitPath = ":jail")

        assertEquals(emptyList(), PlatformImport().check(sources))
    }

    @Test
    fun GIVEN_api_unit_WHEN_any_file_imports_a_project_technology_THEN_reports_it(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.api.rating.component",
                "RatingComponent.kt",
                "import com.mongodb.client.MongoClient\n\nclass RatingComponent"
            )
            .load(
                UnitKind.API,
                unitPath = ":gui:api",
                vocabulary = SourceTree.NO_PROJECT_WORDS.copy(technologyWords = setOf("mongodb"))
            )

        assertEquals(
            listOf("com.mongodb.client.MongoClient"),
            PlatformImport().check(sources).map(Violation::subject)
        )
    }

    @Test
    fun GIVEN_technology_word_WHEN_it_is_a_part_of_a_longer_segment_or_names_the_units_own_package_THEN_accepts_it(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.jail.jail.model",
                "Jail.kt",
                """
                import com.mongodbx.Client
                import x.jail.jail.mongodb.MongoSettings

                class Jail
                """.trimIndent()
            )
            .main(
                "x.jail.jail.mongodb",
                "MongoSettings.kt",
                "class MongoSettings"
            )
            .load(
                UnitKind.IMPL,
                unitPath = ":jail",
                vocabulary = SourceTree.NO_PROJECT_WORDS.copy(technologyWords = setOf("mongodb"))
            )

        assertEquals(emptyList(), PlatformImport().check(sources))
    }

    @Test
    fun GIVEN_decompose_import_WHEN_in_model_api_and_usecase_THEN_reports_each(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.offer.offer.model",
                "OfferContext.kt",
                "import com.arkivanov.decompose.ComponentContext\n\nclass OfferContext"
            )
            .main(
                "x.offer.offer.api",
                "OfferRepository.kt",
                "import com.arkivanov.decompose.value.Value\n\ninterface OfferRepository"
            )
            .main(
                "x.offer.offer.usecase",
                "LoadOfferUseCase.kt",
                "import com.arkivanov.essenty.lifecycle.Lifecycle\n\nclass LoadOfferUseCase"
            )
            .main(
                "x.offer.offer.component",
                "OfferComponent.kt",
                "import com.arkivanov.decompose.ComponentContext\n\ninterface OfferComponent"
            )
            .load(UnitKind.IMPL, unitPath = ":offer")

        assertEquals(
            listOf(
                "com.arkivanov.decompose.ComponentContext",
                "com.arkivanov.decompose.value.Value",
                "com.arkivanov.essenty.lifecycle.Lifecycle"
            ),
            PlatformImport().check(sources).map(Violation::subject).sorted()
        )
    }

    @Test
    fun GIVEN_api_unit_WHEN_component_imports_decompose_THEN_allows_it_but_not_in_the_other_kinds(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.payment.api.offer.component",
                "OfferComponent.kt",
                """
                import com.arkivanov.decompose.ComponentContext
                import com.arkivanov.decompose.value.Value

                interface OfferComponent
                """
            )
            .main(
                "x.payment.api.offer.usecase",
                "LoadOfferUseCase.kt",
                "import com.arkivanov.decompose.ComponentContext\n\ninterface LoadOfferUseCase"
            )
            .main(
                "x.payment.api.offer.util",
                "OfferExt.kt",
                "import com.arkivanov.decompose.value.Value\n\nfun format() = Unit"
            )
            .load(UnitKind.API, unitPath = ":payment:api")

        assertEquals(
            listOf("com.arkivanov.decompose.ComponentContext", "com.arkivanov.decompose.value.Value"),
            PlatformImport().check(sources).map(Violation::subject).sorted()
        )
        assertEquals(
            listOf(
                "src/main/kotlin/x/payment/api/offer/usecase/LoadOfferUseCase.kt",
                "src/main/kotlin/x/payment/api/offer/util/OfferExt.kt"
            ),
            PlatformImport().check(sources).map(Violation::path).sorted()
        )
    }

    @Test
    fun GIVEN_compose_ui_unit_WHEN_state_holder_imports_compose_ui_THEN_reports_only_the_ui_types(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.paywall.impl.checkout.viewmodel/CheckoutViewModel.kt",
                """
                import androidx.compose.foundation.layout.PaddingValues
                import androidx.compose.runtime.mutableStateOf
                import androidx.compose.ui.graphics.Color
                import androidx.lifecycle.ViewModel
                import org.jetbrains.compose.ui.tooling.preview.Preview
                class CheckoutViewModel
                """
            )
            .main(
                "x.paywall.impl.checkout.feature/DefaultCheckoutFeature.kt",
                """
                import androidx.compose.material3.SnackbarHostState
                import androidx.compose.runtime.State
                class DefaultCheckoutFeature
                """
            )
            .main(
                "x.paywall.impl.checkout.composable.screen/CheckoutScreenComposable.kt",
                """
                import androidx.compose.foundation.layout.PaddingValues
                import androidx.compose.ui.graphics.Color
                fun checkout() = Unit
                """
            )
            .main(
                "x.paywall.impl.checkout.component/DefaultCheckoutComponent.kt",
                "import androidx.compose.ui.Modifier\nclass DefaultCheckoutComponent"
            )
            .load(UnitKind.IMPL, unitPath = ":paywall:impl", compose = true)

        val violations = PlatformImport().check(sources)

        assertEquals(
            listOf(
                "androidx.compose.foundation.layout.PaddingValues",
                "androidx.compose.material3.SnackbarHostState",
                "androidx.compose.ui.graphics.Color",
                "org.jetbrains.compose.ui.tooling.preview.Preview"
            ),
            violations.map(Violation::subject).sorted()
        )
        assertEquals(
            setOf(
                "src/main/kotlin/x/paywall/impl/checkout/viewmodel/CheckoutViewModel.kt",
                "src/main/kotlin/x/paywall/impl/checkout/feature/DefaultCheckoutFeature.kt"
            ),
            violations.map(Violation::path).toSet()
        )
    }

    @Test
    fun GIVEN_unit_without_compose_WHEN_state_holder_imports_compose_ui_THEN_reports_it(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.paywall.impl.checkout.viewmodel",
                "CheckoutViewModel.kt",
                """
                import androidx.compose.ui.graphics.Color
                import androidx.lifecycle.ViewModel

                class CheckoutViewModel
                """
            )
            .load(UnitKind.IMPL, unitPath = ":paywall:impl")

        assertEquals(
            listOf("androidx.compose.ui.graphics.Color"),
            PlatformImport().check(sources).map(Violation::subject)
        )
    }

    @Test
    fun GIVEN_api_unit_with_compose_WHEN_state_holder_interface_imports_compose_THEN_reports_only_the_ui_types(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.payment.api.offer.viewmodel",
                "OfferViewModel.kt",
                """
                import androidx.compose.runtime.State
                import androidx.compose.ui.Modifier

                interface OfferViewModel
                """
            )
            .main(
                "x.payment.api.offer.component",
                "OfferComponent.kt",
                """
                import androidx.compose.runtime.Composable
                import androidx.compose.ui.Modifier

                interface OfferComponent
                """
            )
            .load(
                UnitKind.API,
                unitPath = ":payment:api",
                compose = true
            )

        val violations = PlatformImport().check(sources)

        assertEquals(listOf("androidx.compose.ui.Modifier"), violations.map(Violation::subject))
        assertEquals(
            listOf("src/main/kotlin/x/payment/api/offer/viewmodel/OfferViewModel.kt"),
            violations.map(Violation::path)
        )
    }

    @Test
    fun GIVEN_ui_core_unit_WHEN_stubs_theme_and_util_checked_THEN_reports_nothing(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.core.ui.stub/StubSheetComponent.kt",
                """
                import androidx.compose.runtime.Composable
                import androidx.compose.ui.Modifier
                class StubSheetComponent
                """
            )
            .main(
                "x.core.ui.theme/AppTheme.kt",
                """
                import androidx.compose.runtime.Composable
                @Composable fun AppTheme() = Unit
                """
            )
            .main(
                "x.core.ui.util/DrawableResourceExt.kt",
                """
                import androidx.compose.runtime.Composable
                import org.jetbrains.compose.resources.DrawableResource
                @Composable fun DrawableResource.asPainter() = Unit
                """
            )
            .load(
                UnitKind.CORE,
                unitPath = ":design:tokens",
                compose = true
            )

        assertEquals(emptyList(), PlatformImport().check(sources))
    }

    @Test
    fun GIVEN_ui_core_unit_WHEN_model_and_state_holder_checked_THEN_reports_only_forbidden_imports(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.core.ui.model/ThemeModel.kt",
                """
                import androidx.compose.ui.graphics.Color
                import androidx.lifecycle.ViewModel
                class ThemeModel
                """
            )
            .main(
                "x.core.ui.viewmodel/SheetViewModel.kt",
                """
                import androidx.compose.ui.Modifier
                class SheetViewModel
                """
            )
            .load(
                UnitKind.CORE,
                unitPath = ":design:tokens",
                compose = true
            )

        assertEquals(
            listOf("androidx.compose.ui.Modifier", "androidx.lifecycle.ViewModel"),
            PlatformImport().check(sources).map(Violation::subject).sorted()
        )
    }

    @Test
    fun GIVEN_kmp_ui_core_unit_WHEN_android_main_composable_imports_platform_ui_THEN_reports_nothing(
        @TempDir
        directory: File
    ) {
        val tree = SourceTree(directory)
            .main(
                "androidMain",
                "x.core.ui.composable",
                "BackHandler.android.kt",
                """
                import android.content.Context
                import androidx.activity.compose.BackHandler

                fun BackHandlerComposable() = Unit
                """
            )
        val androidDir = File(directory, "src/androidMain/kotlin").absolutePath
        val context = UnitContext(
            kind = UnitKind.CORE,
            publishedLibrary = false,
            technologyWords = emptySet(),
            compilations = listOf(
                UnitContext.Compilation(
                    "androidJvm:android:main",
                    mapOf("androidMain" to setOf(androidDir)),
                    false,
                    true,
                    emptySet()
                )
            )
        )
        val sources = tree.loadMultipleSourceSets(
            UnitKind.CORE,
            context,
            "androidMain"
        )

        assertEquals(emptyList(), PlatformImport().check(sources))
    }

    @Test
    fun GIVEN_core_ui_path_without_compose_metadata_WHEN_stub_imports_platform_THEN_treats_it_as_ui_core(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.core.ui.stub",
                "StubPreview.kt",
                """
                import androidx.compose.ui.Modifier

                class StubPreview
                """
            )
            .load(
                UnitKind.CORE,
                unitPath = ":core:ui",
                compose = false
            )

        assertEquals(emptyList(), PlatformImport().check(sources))
    }
}
