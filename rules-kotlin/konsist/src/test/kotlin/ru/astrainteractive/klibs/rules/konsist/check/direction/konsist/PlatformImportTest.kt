@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.konsist.check.direction.konsist

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.core.unit.model.ProductKind
import ru.astrainteractive.klibs.rules.core.unit.model.UnitContext
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.model.SourceTree
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import java.io.File
import kotlin.test.assertEquals

internal class PlatformImportTest {
    @Test
    fun GIVEN_platform_core_WHEN_importing_bukkit_THEN_only_adapters_and_di_accept_it(
        @TempDir
        directory: File
    ) {
        val tree = SourceTree(directory)
            .main("x.core.item/BukkitItem.kt", "import org.bukkit.Material\nclass BukkitItem")
        val rejectedKinds = listOf(
            "api",
            "model",
            "usecase"
        )
        (rejectedKinds + "di").forEach { kind ->
            tree.main("x.core.item.$kind/Consumer.kt", "import org.bukkit.Material\nclass Consumer")
        }
        val sources = tree.load(
            UnitKind.CORE_PLATFORM,
            rootPackage = "x.core",
            unitPath = ":modules:core:bukkit"
        )

        assertEquals(
            rejectedKinds.map { kind -> "src/main/kotlin/x/core/item/$kind/Consumer.kt" }.sorted(),
            PlatformImport().check(sources).map(Violation::path).sorted()
        )
    }

    private fun coreTree(directory: File): SourceTree {
        return SourceTree(directory)
            .main(
                "commonMain",
                "x.core.http.di",
                "HttpModule.kt",
                """
                import io.ktor.client.HttpClient
                import io.ktor.client.engine.HttpClientEngine
                import io.ktor.client.engine.HttpClientEngineFactory
                import io.ktor.serialization.kotlinx.json.json
                class HttpModule
                """
            )
            .main(
                "androidMain",
                "x.core.context.util",
                "ContextExt.kt",
                """
                import android.content.Context
                import androidx.core.content.ContextCompat
                fun Context.name() = packageName
                """
            )
            .main(
                "commonMain",
                "x.core.http.model",
                "HttpModel.kt",
                "import io.ktor.client.HttpClient\nclass HttpModel"
            )
            .main(
                "commonMain",
                "x.core.http.api",
                "HttpApi.kt",
                "import io.ktor.client.HttpClient\ninterface HttpApi"
            )
            .main(
                "commonMain",
                "x.core.http.usecase",
                "GetHttpUseCase.kt",
                "import io.ktor.client.HttpClient\nclass GetHttpUseCase"
            )
            .main(
                "commonMain",
                "x.core.context.util",
                "CommonContextExt.kt",
                "import android.content.Context\nimport androidx.core.content.ContextCompat\nclass CommonContextExt"
            )
            .main(
                "commonMain",
                "x.core.http.di",
                "ServerModule.kt",
                "import io.ktor.server.netty.Netty\nimport io.ktor.client.engine.android.Android\nclass ServerModule"
            )
    }

    private fun coreContext(directory: File): UnitContext {
        return UnitContext(
            UnitKind.CORE,
            ProductKind.APP,
            false,
            emptySet(),
            listOf(
                UnitContext.Compilation(
                    "androidJvm:android:main",
                    mapOf(
                        "commonMain" to setOf(File(directory, "src/commonMain/kotlin").absolutePath),
                        "androidMain" to setOf(File(directory, "src/androidMain/kotlin").absolutePath)
                    ),
                    false,
                    false,
                    emptySet()
                )
            )
        )
    }

    @Test
    fun GIVEN_core_common_di_and_android_util_WHEN_checked_THEN_allows_local_integrations(
        @TempDir
        directory: File
    ) {
        val tree = coreTree(directory)
        val context = coreContext(directory)
        val sources = tree.loadMultipleSourceSets(
            UnitKind.CORE,
            context,
            "commonMain",
            "androidMain"
        )

        assertEquals(
            listOf(
                "android.content.Context",
                "androidx.core.content.ContextCompat",
                "io.ktor.client.HttpClient",
                "io.ktor.client.HttpClient",
                "io.ktor.client.HttpClient",
                "io.ktor.client.engine.android.Android",
                "io.ktor.server.netty.Netty"
            ),
            PlatformImport().check(sources).map(Violation::subject).sorted()
        )
    }

    @Test
    fun GIVEN_custom_android_and_shared_source_sets_WHEN_checked_THEN_uses_compilation_membership(
        @TempDir
        directory: File
    ) {
        val tree = SourceTree(directory)
            .main(
                "androidSharedMain",
                "x.core.context.util",
                "AndroidContextExt.kt",
                "import android.content.Context\nfun Context.name() = packageName"
            )
            .main(
                "mobileMain",
                "x.core.context.util",
                "MobileContextExt.kt",
                "import android.content.Context\nclass MobileContextExt"
            )
        val android = File(directory, "src/androidSharedMain/kotlin").absolutePath
        val mobile = File(directory, "src/mobileMain/kotlin").absolutePath
        val context = UnitContext(
            UnitKind.CORE,
            ProductKind.APP,
            false,
            emptySet(),
            listOf(
                UnitContext.Compilation(
                    "androidJvm:android:main",
                    mapOf(
                        "androidSharedMain" to setOf(android),
                        "mobileMain" to setOf(mobile)
                    ),
                    false,
                    false,
                    emptySet()
                ),
                UnitContext.Compilation(
                    "native-ios_arm64:ios:main",
                    mapOf("mobileMain" to setOf(mobile)),
                    false,
                    false,
                    emptySet()
                )
            )
        )
        val sources = tree.loadMultipleSourceSets(
            UnitKind.CORE,
            context,
            "androidSharedMain",
            "mobileMain"
        )

        assertEquals(listOf("android.content.Context"), PlatformImport().check(sources).map(Violation::subject))
    }

    @Test
    fun GIVEN_platform_imports_in_model_api_and_usecase_WHEN_checked_THEN_reports_each(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.jail.jail.model",
                "Jail.kt",
                "import org.bukkit.Location\n\nclass Jail"
            )
            .main(
                "x.jail.jail.api",
                "JailRepository.kt",
                "import io.ktor.http.*\n\ninterface JailRepository"
            )
            .main(
                "x.jail.jail.usecase",
                "JailPlayerUseCase.kt",
                "import net.minecraft.world.Level\n\nclass JailPlayerUseCase"
            )
            .main(
                "x.jail.jail.command",
                "JailCommand.kt",
                "import org.bukkit.command.Command\n\ninternal class JailCommand"
            )
            .main(
                "x.jail.jail.util",
                "LocationExt.kt",
                """
                import kotlin.time.Duration

                fun format(duration: Duration): String = duration.toString()
                """
            )
            .load(UnitKind.CONTEXT, unitPath = ":jail")

        val subjects = PlatformImport().check(sources).map(Violation::subject).sorted()

        assertEquals(
            listOf(
                "io.ktor.http.*",
                "net.minecraft.world.Level",
                "org.bukkit.Location"
            ),
            subjects
        )
    }

    @Test
    fun GIVEN_api_unit_WHEN_checked_THEN_every_file_is_platform_free(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.api.rating.component",
                "RatingComponent.kt",
                "import org.bukkit.entity.Player\n\nclass RatingComponent"
            )
            .load(UnitKind.API, unitPath = ":gui:api")

        assertEquals(
            listOf("org.bukkit.entity.Player"),
            PlatformImport().check(sources).map(Violation::subject)
        )
    }

    @Test
    fun GIVEN_api_unit_whose_component_declares_render_WHEN_checked_THEN_reports_only_the_other_platform_imports(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.payment.api.offer.component",
                "OfferComponent.kt",
                """
                import androidx.compose.runtime.Composable
                import androidx.lifecycle.ViewModel

                interface OfferComponent
                """
            )
            .main(
                "x.payment.api.offer.usecase",
                "LoadOfferUseCase.kt",
                "import androidx.compose.runtime.State\n\ninterface LoadOfferUseCase"
            )
            .load(
                UnitKind.API,
                unitPath = ":payment:api",
                compose = true
            )

        assertEquals(
            listOf("androidx.compose.runtime.State", "androidx.lifecycle.ViewModel"),
            PlatformImport().check(sources).map(Violation::subject).sorted()
        )
    }

    @Test
    fun GIVEN_compose_ui_unit_WHEN_checked_THEN_its_model_may_import_compose_but_no_other_platform(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.paywall.impl.model",
                "BenefitContent.kt",
                """
                import androidx.compose.ui.graphics.painter.Painter
                import androidx.room.Entity
                import org.jetbrains.compose.resources.StringResource

                class BenefitContent
                """
            )
            .main(
                "x.paywall.impl.api",
                "PaywallRepository.kt",
                "import androidx.compose.runtime.State\n\ninterface PaywallRepository"
            )
            .main(
                "x.paywall.impl.composable",
                "BenefitComposable.kt",
                "import androidx.compose.runtime.Composable\n\nfun benefit() = Unit"
            )
            .load(
                UnitKind.IMPL,
                unitPath = ":paywall:impl",
                compose = true
            )

        val subjects = PlatformImport().check(sources).map(Violation::subject).sorted()

        assertEquals(listOf("androidx.compose.runtime.State", "androidx.room.Entity"), subjects)
    }

    @Test
    fun GIVEN_unit_without_composables_WHEN_model_imports_compose_THEN_reports_it(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.paywall.api.model",
                "Plan.kt",
                "import androidx.compose.ui.graphics.Color\n\nclass Plan"
            )
            .load(UnitKind.CONTEXT, unitPath = ":paywall:api")

        assertEquals(
            listOf("androidx.compose.ui.graphics.Color"),
            PlatformImport().check(sources).map(Violation::subject)
        )
    }

    @Test
    fun GIVEN_fully_qualified_platform_types_WHEN_checked_THEN_reports_them_but_not_text(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.jail.jail.model",
                "Jail.kt",
                """
                // io.ktor.http.URLBuilder
                class Jail(
                    val location: org.bukkit.Location,
                    val server: org.spigotmc.Server
                ) {
                    val text = "io.papermc.paper.Server"
                }
                """
            )
            .load(UnitKind.CONTEXT, unitPath = ":jail")

        assertEquals(
            listOf("org.bukkit.Location", "org.spigotmc.Server"),
            PlatformImport().check(sources).map(Violation::subject).sorted()
        )
    }

    @Test
    fun GIVEN_framework_exception_subclass_WHEN_in_entry_point_model_THEN_allows_only_the_base_type(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.command.rating.model/RatingCommandException.kt",
                """
                import org.bukkit.command.CommandException as FrameworkFailure
                import org.bukkit.Location
                import org.bukkit.command.OtherException

                class RatingCommandException : FrameworkFailure()
                """
            )
            .main(
                "x.command.rating.model/OtherCommandException.kt",
                "class OtherCommandException : org.bukkit.command.CommandException()"
            )
            .main(
                "x.command.rating.model/PlainCommandException.kt",
                "import org.bukkit.command.CommandException\nclass PlainCommandException : CommandException()"
            )
            .load(UnitKind.ENTRY_POINT, rootPackage = "x.command")

        assertEquals(
            listOf("org.bukkit.Location", "org.bukkit.command.OtherException"),
            PlatformImport().check(sources).map(Violation::subject).sorted()
        )
    }

    @Test
    fun GIVEN_framework_exception_subclass_WHEN_in_model_of_other_units_THEN_reports_the_base_type(
        @TempDir
        directory: File
    ) {
        val tree = SourceTree(directory)
            .main(
                "x.command.rating.model/RatingCommandException.kt",
                "import org.bukkit.command.CommandException\nclass RatingCommandException : CommandException()"
            )
        val units = listOf(
            UnitKind.CONTEXT,
            UnitKind.IMPL
        )

        units.forEach { unitKind ->
            assertEquals(
                listOf("org.bukkit.command.CommandException"),
                PlatformImport().check(tree.load(unitKind, rootPackage = "x.command")).map(Violation::subject),
                unitKind.name
            )
        }
    }

    @Test
    fun GIVEN_framework_exception_in_a_platform_free_api_WHEN_checked_THEN_keeps_the_boundary(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.command.api.rating.model/RatingCommandException.kt",
                "import org.bukkit.command.CommandException\nclass RatingCommandException : CommandException()"
            )
            .load(UnitKind.API, rootPackage = "x.command.api")

        assertEquals(
            listOf("org.bukkit.command.CommandException"),
            PlatformImport().check(sources).map(Violation::subject)
        )
    }

    @Test
    fun GIVEN_exception_type_in_contract_and_core_WHEN_checked_THEN_keeps_platform_types_out(
        @TempDir
        directory: File
    ) {
        val tree = SourceTree(directory)
            .main(
                "x.offer.api/OfferApi.kt",
                "import org.bukkit.command.CommandException\ninterface OfferApi { fun fail(): CommandException }"
            )
            .main("x.offer.theme/Theme.kt", "import androidx.lifecycle.ViewModel\nobject Theme")
            .main("x.outside/Other.kt", "import org.bukkit.Location\nclass Other")

        val context = tree.load(UnitKind.CONTEXT, rootPackage = "x.offer")
        assertEquals(
            listOf("org.bukkit.command.CommandException"),
            PlatformImport().check(context).map(Violation::subject)
        )
        val core = tree.load(UnitKind.CORE_API, rootPackage = "x.offer")
        assertEquals(3, PlatformImport().check(core).size)
    }

    @Test
    fun GIVEN_core_registration_interfaces_WHEN_checked_THEN_allows_only_signature_framework_types(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.core.route/Routes.kt",
                """
                import io.ktor.server.routing.Routing
                fun interface Routes { fun register(routing: Routing) }
            """
            )
            .main(
                "x.core.command/Commands.kt",
                """
                import org.bukkit.command.CommandMap as Context
                interface Commands { fun attach(context: Context): Unit }
            """
            )
            .main(
                "x.core.route/Qualified.kt",
                """
                fun interface Qualified { fun install(routing: io.ktor.server.routing.Routing) }
            """
            )
            .load(UnitKind.CORE, rootPackage = "x.core")

        assertEquals(emptyList(), PlatformImport().check(sources))
    }

    @Test
    fun GIVEN_framework_imports_outside_registration_signature_WHEN_checked_THEN_keeps_restrictions(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.core.route/Routes.kt",
                """
                import io.ktor.server.routing.Routing
                import io.ktor.client.HttpClient
                fun interface Routes { fun register(routing: Routing) }
            """
            )
            .main(
                "x.core.model/Model.kt",
                """
                import io.ktor.server.routing.Routing
                interface Model { val routing: Routing }
            """
            )
            .main(
                "x.core.api/Api.kt",
                """
                import io.ktor.server.routing.Routing
                interface Api { fun register(routing: Routing) }
            """
            )
            .main(
                "x.core.usecase/UseCase.kt",
                """
                import io.ktor.server.routing.Routing
                class UseCase(val routing: Routing)
            """
            )
            .load(UnitKind.CORE, rootPackage = "x.core")

        assertEquals(4, PlatformImport().check(sources).size)
    }

    @Test
    fun GIVEN_registration_interface_in_platform_free_api_unit_WHEN_checked_THEN_reports_platform(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.core.route/Routes.kt",
                """
                import io.ktor.server.routing.Routing
                interface Routes { fun register(routing: Routing) }
            """
            )
            .load(UnitKind.CORE_API, rootPackage = "x.core")

        assertEquals(1, PlatformImport().check(sources).size)
    }

    @Test
    fun GIVEN_implementation_sharing_registration_file_WHEN_checked_THEN_does_not_exempt_whole_file(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.core.route/Routes.kt",
                """
                import io.ktor.server.routing.Routing
                interface Routes { fun register(routing: Routing) }
                class Other(val routing: Routing)
            """
            )
            .load(UnitKind.CORE, rootPackage = "x.core")

        assertEquals(1, PlatformImport().check(sources).size)
    }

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
                UnitKind.CONTEXT,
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
            .load(UnitKind.CONTEXT, unitPath = ":jail")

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
                "import com.mongodbx.Client\nimport x.jail.jail.mongodb.MongoSettings\n\nclass Jail"
            )
            .main(
                "x.jail.jail.mongodb",
                "MongoSettings.kt",
                "class MongoSettings"
            )
            .load(
                UnitKind.CONTEXT,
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
            .load(UnitKind.CONTEXT, unitPath = ":offer")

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
                "x.paywall.impl.checkout.viewmodel",
                "CheckoutViewModel.kt",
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
                "x.paywall.impl.checkout.feature",
                "DefaultCheckoutFeature.kt",
                """
                import androidx.compose.material3.SnackbarHostState
                import androidx.compose.runtime.State

                class DefaultCheckoutFeature
                """
            )
            .main(
                "x.paywall.impl.checkout.composable.screen",
                "CheckoutScreenComposable.kt",
                """
                import androidx.compose.foundation.layout.PaddingValues
                import androidx.compose.ui.graphics.Color

                fun checkout() = Unit
                """
            )
            .main(
                "x.paywall.impl.checkout.component",
                "DefaultCheckoutComponent.kt",
                "import androidx.compose.ui.Modifier\n\nclass DefaultCheckoutComponent"
            )
            .load(
                UnitKind.IMPL,
                unitPath = ":paywall:impl",
                compose = true
            )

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
}

