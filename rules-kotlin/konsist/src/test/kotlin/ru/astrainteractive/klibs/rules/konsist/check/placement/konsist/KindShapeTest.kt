@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.konsist.check.placement.konsist

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.core.unit.model.ProductKind
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.model.SourceTree
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import java.io.File
import kotlin.test.assertEquals

internal class KindShapeTest {

    @Test
    fun GIVEN_unsplit_generator_WHEN_files_lie_in_concepts_THEN_requires_kinds(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.generator.price/CoreCellValue.kt", "sealed interface CoreCellValue")
            .main("x.generator.price/XlsxPriceSource.kt", "class XlsxPriceSource")
            .main("x.generator.recipe/BukkitRecipeProvider.kt", "class BukkitRecipeProvider")
            .main("x.generator.recipe.model/Recipe.kt", "data class Recipe(val material: String)")
            .main("x.generator.recipe.bukkit/BukkitRecipes.kt", "class BukkitRecipes")
            .load(
                UnitKind.CONTEXT,
                rootPackage = "x.generator",
                vocabulary = SourceTree.NO_PROJECT_WORDS.copy(technologyWords = setOf("bukkit"))
            )

        assertEquals(
            listOf(
                "BukkitRecipeProvider",
                "CoreCellValue",
                "XlsxPriceSource"
            ),
            KindShape().check(sources).map(Violation::subject).sorted()
        )
    }

    @Test
    fun GIVEN_platform_core_adapters_WHEN_checked_THEN_accepts_concepts_but_rejects_loose_root_files(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.core.economy/BukkitCurrencyEconomyProviderResolver.kt",
                "internal class BukkitCurrencyEconomyProviderResolver"
            )
            .main("x.core.item/ItemStackSerializer.kt", "object ItemStackSerializer")
            .main("x.core.item/MaterialSerializer.kt", "object MaterialSerializer")
            .main("x.core.item/SpigotShopItemStack.kt", "sealed interface SpigotShopItemStack")
            .main("x.core.item/SpigotTitleItemStack.kt", "sealed interface SpigotTitleItemStack")
            .main("x.core.item.api/ShopItemStack.kt", "interface ShopItemStack")
            .main("x.core.item.model/ItemKey.kt", "data class ItemKey(val value: String)")
            .main("x.core.format.di/ShopFormatModule.kt", "class ShopFormatModule")
            .main("x.core/LooseAdapter.kt", "internal class LooseAdapter")
            .load(
                UnitKind.CORE_PLATFORM,
                rootPackage = "x.core",
                unitPath = ":modules:core:bukkit"
            )

        assertEquals(listOf("LooseAdapter"), KindShape().check(sources).map(Violation::subject))
    }

    @Test
    fun GIVEN_loose_files_and_nested_kind_packages_WHEN_checked_THEN_reports_each(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.api",
                "GuiApi.kt",
                "class GuiApi"
            )
            .main(
                "x.gui.api.rating",
                "RatingHelpers.kt",
                "fun rate() = Unit"
            )
            .main(
                "x.gui.api.rating.model",
                "Rating.kt",
                "class Rating"
            )
            .main(
                "x.gui.api.rating.model.extra",
                "Extra.kt",
                "class Extra"
            )
            .main(
                "x.gui.api.rating.memory.cache",
                "Cache.kt",
                "class Cache"
            )
            .main(
                "x.gui.api.di",
                "GuiModule.kt",
                "class GuiModule"
            )
            .load(UnitKind.API, unitPath = ":gui:api")

        val messages = KindShape().check(sources).map(Violation::message).sorted()

        assertEquals(
            listOf(
                "Move Extra out of 'rating/model/extra': a kind package holds only files.",
                "Move GuiApi into a kind package: the unit root holds only packages.",
                "Move RatingHelpers into a kind package of 'rating': a concept package holds only packages.",
            ),
            messages
        )
    }

    @Test
    fun GIVEN_technology_unit_and_entry_point_WHEN_checked_THEN_accepts_their_exceptions(
        @TempDir
        directory: File
    ) {
        val technology = SourceTree(File(directory, "exposed"))
            .main(
                "x.data.exposed.rating",
                "ExposedRatingRepository.kt",
                "class ExposedRatingRepository"
            )
            .main(
                "x.data.exposed.rating.table",
                "UserRatingTable.kt",
                "object UserRatingTable"
            )
            .load(UnitKind.TECHNOLOGY, unitPath = ":modules:data:exposed")
        val entryPoint = SourceTree(File(directory, "bukkit"))
            .main(
                "x.astrarating",
                "AstraRating.kt",
                "class AstraRating"
            )
            .main(
                "x.astrarating.di",
                "RootModule.kt",
                "class RootModule"
            )
            .load(UnitKind.ENTRY_POINT, unitPath = ":instances:bukkit")

        assertEquals(emptyList(), KindShape().check(technology) + KindShape().check(entryPoint))
    }

    @Test
    fun GIVEN_file_in_a_compose_theme_package_WHEN_checked_THEN_accepts_it_as_a_kind(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.paywall.impl.splash.theme",
                "PaywallMotion.kt",
                "internal object PaywallMotion"
            )
            .main(
                "x.paywall.impl.splash.model",
                "Plan.kt",
                "class Plan"
            )
            .load(UnitKind.CONTEXT, unitPath = ":paywall:impl")

        assertEquals(emptyList(), KindShape().check(sources))
    }

    @Test
    fun GIVEN_database_kind_package_inside_a_technology_WHEN_checked_THEN_accepts_it(
        @TempDir
        directory: File
    ) {
        val technology = SourceTree(File(directory, "exposed"))
            .main(
                "x.data.exposed.rating",
                "ExposedRatingRepository.kt",
                "class ExposedRatingRepository"
            )
            .main(
                "x.data.exposed.database",
                "RatingDatabase.kt",
                "class RatingDatabase"
            )
            .load(UnitKind.TECHNOLOGY, unitPath = ":modules:data:exposed")
        val context = SourceTree(File(directory, "jail"))
            .main(
                "x.jail.jail.api",
                "JailRepository.kt",
                "interface JailRepository"
            )
            .main(
                "x.jail.jail.exposed.database",
                "JailDatabase.kt",
                "class JailDatabase"
            )
            .load(UnitKind.CONTEXT, unitPath = ":jail")

        assertEquals(emptyList(), KindShape().check(technology) + KindShape().check(context))
    }

    @Test
    fun GIVEN_composable_with_one_level_of_singular_sub_packages_WHEN_checked_THEN_accepts_it(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.paywall.impl.composable.screen",
                "SplashScreenComposable.kt",
                "fun SplashScreen() = Unit"
            )
            .main(
                "x.paywall.impl.composable.component",
                "HeroCopyComposable.kt",
                "fun HeroCopy() = Unit"
            )
            .main(
                "x.paywall.impl.composable.layout",
                "ScrollFadeComposable.kt",
                "fun ScrollFade() = Unit"
            )
            .main(
                "x.paywall.impl.offer.composable",
                "OfferComposable.kt",
                "fun Offer() = Unit"
            )
            .load(UnitKind.CONTEXT, unitPath = ":paywall:impl")

        assertEquals(emptyList(), KindShape().check(sources))
    }

    @Test
    fun GIVEN_composable_sub_packages_against_the_compose_rule_WHEN_checked_THEN_reports_each(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.paywall.impl.composable.screen",
                "SplashScreenComposable.kt",
                "fun SplashScreen() = Unit"
            )
            .main(
                "x.paywall.impl.composable",
                "LooseComposable.kt",
                "fun Loose() = Unit"
            )
            .main(
                "x.paywall.impl.composable.model",
                "BenefitContent.kt",
                "class BenefitContent"
            )
            .main(
                "x.paywall.impl.composable.util",
                "ModifierExt.kt",
                "fun format() = Unit"
            )
            .main(
                "x.paywall.impl.composable.theme",
                "PaywallMotion.kt",
                "object PaywallMotion"
            )
            .main(
                "x.paywall.impl.composable.components",
                "CardComposable.kt",
                "fun Card() = Unit"
            )
            .main(
                "x.paywall.impl.composable.address",
                "AddressComposable.kt",
                "fun Address() = Unit"
            )
            .main(
                "x.paywall.impl.composable.layout.frame",
                "FrameComposable.kt",
                "fun Frame() = Unit"
            )
            .load(UnitKind.CONTEXT, unitPath = ":paywall:impl")

        val messages = KindShape().check(sources).map(Violation::message).sorted()

        assertEquals(
            listOf(
                "Move BenefitContent out of 'composable/model': model is a kind of the level, never a sub-package " +
                    "of composable.",
                "Move FrameComposable out of 'composable/layout/frame': a composable sub-package holds only files.",
                "Move LooseComposable into a sub-package of 'composable': composable holds files or sub-packages, " +
                    "never both.",
                "Move ModifierExt out of 'composable/util': util is a kind of the level, never a sub-package of " +
                    "composable.",
                "Move PaywallMotion out of 'composable/theme': theme is a kind of the level, never a sub-package of " +
                    "composable.",
            ),
            messages
        )
    }

    @Test
    fun GIVEN_memory_packages_in_an_app_api_unit_WHEN_checked_THEN_reports_each(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                packageName = "x.payment.api.offer.memory",
                fileName = "InMemoryOfferRepository.kt",
                code = "class InMemoryOfferRepository"
            )
            .main(
                packageName = "x.payment.api.offer.memory.cache",
                fileName = "InMemoryOfferCache.kt",
                code = "class InMemoryOfferCache"
            )
            .main(
                packageName = "x.payment.api.offer.api",
                fileName = "OfferRepository.kt",
                code = "interface OfferRepository"
            )
            .load(
                UnitKind.API,
                rootPackage = "x.payment.api",
                productKind = ProductKind.APP
            )

        val messages = KindShape().check(sources).map(Violation::message).sorted()

        assertEquals(
            expected = listOf(
                "Move InMemoryOfferCache out of 'offer/memory/cache': an app's api unit holds no memory " +
                    "implementation; move it to the feature's impl unit, or make it a stub.",
                "Move InMemoryOfferRepository out of 'offer/memory': an app's api unit holds no memory " +
                    "implementation; move it to the feature's impl unit, or make it a stub.",
            ),
            actual = messages
        )
    }

    @Test
    fun GIVEN_technology_and_entry_point_kinds_in_an_app_api_unit_WHEN_checked_THEN_reports_each(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                packageName = "x.payment.api.offer.exposed",
                fileName = "ExposedOfferRepository.kt",
                code = "class ExposedOfferRepository"
            )
            .main(
                packageName = "x.payment.api.offer.command",
                fileName = "OfferCommand.kt",
                code = "class OfferCommand"
            )
            .main(
                packageName = "x.payment.api.offer.api",
                fileName = "OfferRepository.kt",
                code = "interface OfferRepository"
            )
            .load(
                UnitKind.API,
                rootPackage = "x.payment.api",
                productKind = ProductKind.APP
            )

        val messages = KindShape().check(sources).map(Violation::message).sorted()

        assertEquals(
            expected = listOf(
                "Move ExposedOfferRepository out of 'offer/exposed': an app's api unit holds only the api, model, " +
                    "util, usecase, stub, di, component, viewmodel, feature kinds, not exposed.",
                "Move OfferCommand out of 'offer/command': an app's api unit holds only the api, model, util, " +
                    "usecase, stub, di, component, viewmodel, feature kinds, not command.",
            ),
            actual = messages
        )
    }

    @Test
    fun GIVEN_state_holder_implementations_in_an_app_api_unit_WHEN_checked_THEN_reports_each(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                packageName = "x.payment.api.offer.component",
                fileName = "DefaultOfferComponent.kt",
                code = "class DefaultOfferComponent : OfferComponent"
            )
            .main(
                packageName = "x.payment.api.offer.component",
                fileName = "OfferComponent.kt",
                code = "interface OfferComponent"
            )
            .main(
                packageName = "x.payment.api.offer.viewmodel",
                fileName = "OfferState.kt",
                code = "interface OfferState"
            )
            .main(
                packageName = "x.payment.api.offer.viewmodel",
                fileName = "OfferHelpers.kt",
                code = "interface OfferViewModel\n\nfun format() = Unit"
            )
            .main(
                packageName = "x.payment.api.offer.feature",
                fileName = "DefaultOfferFeature.kt",
                code = "class DefaultOfferFeature : OfferFeature"
            )
            .load(
                UnitKind.API,
                rootPackage = "x.payment.api",
                productKind = ProductKind.APP
            )

        val messages = KindShape().check(sources).map(Violation::message).sorted()

        assertEquals(
            expected = listOf(
                "Move DefaultOfferComponent out of 'offer/component': an app's api unit holds only interfaces " +
                    "named ...Component in component; move the implementation to the feature's impl unit.",
                "Move DefaultOfferFeature out of 'offer/feature': an app's api unit holds only interfaces " +
                    "named ...Feature in feature; move the implementation to the feature's impl unit.",
                "Move OfferHelpers out of 'offer/viewmodel': an app's api unit holds only interfaces " +
                    "named ...ViewModel in viewmodel; move the implementation to the feature's impl unit.",
                "Move OfferState out of 'offer/viewmodel': an app's api unit holds only interfaces " +
                    "named ...ViewModel in viewmodel; move the implementation to the feature's impl unit.",
            ),
            actual = messages
        )
    }

    @Test
    fun GIVEN_technology_and_entry_point_kinds_in_a_plugin_api_unit_WHEN_checked_THEN_accepts_them(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                packageName = "x.jail.api.jail.command",
                fileName = "JailCommand.kt",
                code = "class JailCommand"
            )
            .main(
                packageName = "x.jail.api.jail.file",
                fileName = "FileJailRepository.kt",
                code = "class FileJailRepository"
            )
            .load(
                UnitKind.API,
                rootPackage = "x.jail.api",
                productKind = ProductKind.PLATFORM_PLUGIN
            )

        assertEquals(expected = emptyList(), actual = KindShape().check(sources))
    }

    @Test
    fun GIVEN_api_unit_without_product_kind_WHEN_checked_THEN_reports_no_kind(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                packageName = "x.payment.api.offer.memory",
                fileName = "InMemoryOfferRepository.kt",
                code = "class InMemoryOfferRepository"
            )
            .main(
                packageName = "x.payment.api.offer.command",
                fileName = "OfferCommand.kt",
                code = "class OfferCommand"
            )
            .load(
                UnitKind.API,
                rootPackage = "x.payment.api",
                productKind = null
            )

        assertEquals(expected = emptyList(), actual = KindShape().check(sources))
    }

    @Test
    fun GIVEN_contracts_models_use_cases_stubs_and_state_holders_in_an_app_api_unit_WHEN_checked_THEN_accepts_them(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                packageName = "x.payment.api.offer.api",
                fileName = "OfferRepository.kt",
                code = "interface OfferRepository"
            )
            .main(
                packageName = "x.payment.api.offer.model",
                fileName = "Offer.kt",
                code = "data class Offer(val id: String)"
            )
            .main(
                packageName = "x.payment.api.offer.util",
                fileName = "OfferExt.kt",
                code = "fun Offer.isFree(): Boolean = id.isEmpty()"
            )
            .main(
                packageName = "x.payment.api.offer.usecase",
                fileName = "LoadOfferUseCase.kt",
                code = "interface LoadOfferUseCase"
            )
            .main(
                packageName = "x.payment.api.offer.stub",
                fileName = "StubOfferRepository.kt",
                code = "class StubOfferRepository"
            )
            .main(
                packageName = "x.payment.api.offer.di",
                fileName = "OfferModule.kt",
                code = "class OfferModule"
            )
            .main(
                packageName = "x.payment.api.offer.component",
                fileName = "OfferComponent.kt",
                code = "interface OfferComponent"
            )
            .main(
                packageName = "x.payment.api.offer.viewmodel",
                fileName = "OfferViewModel.kt",
                code = "interface OfferViewModel"
            )
            .main(
                packageName = "x.payment.api.offer.feature",
                fileName = "OfferFeature.kt",
                code = "interface OfferFeature"
            )
            .load(
                UnitKind.API,
                rootPackage = "x.payment.api",
                productKind = ProductKind.APP
            )

        assertEquals(expected = emptyList(), actual = KindShape().check(sources))
    }

    @Test
    fun GIVEN_memory_package_outside_an_app_api_unit_WHEN_checked_THEN_accepts_it(
        @TempDir
        directory: File
    ) {
        val pluginApi = SourceTree(File(directory, "plugin-api"))
            .main(
                packageName = "x.jail.api.jail.memory",
                fileName = "InMemoryJailRepository.kt",
                code = "class InMemoryJailRepository"
            )
            .load(
                UnitKind.API,
                rootPackage = "x.jail.api",
                productKind = ProductKind.PLATFORM_PLUGIN
            )
        val storageContract = SourceTree(File(directory, "storage-contract"))
            .main(
                packageName = "x.data.dao.rating.memory",
                fileName = "InMemoryRatingRepository.kt",
                code = "class InMemoryRatingRepository"
            )
            .load(
                UnitKind.STORAGE_CONTRACT,
                rootPackage = "x.data.dao",
                productKind = ProductKind.APP
            )
        val appImpl = SourceTree(File(directory, "app-impl"))
            .main(
                packageName = "x.payment.impl.offer.memory",
                fileName = "InMemoryOfferRepository.kt",
                code = "class InMemoryOfferRepository"
            )
            .load(
                UnitKind.IMPL,
                rootPackage = "x.payment.impl",
                productKind = ProductKind.APP
            )

        assertEquals(
            expected = emptyList(),
            actual = KindShape().check(pluginApi) + KindShape().check(storageContract) + KindShape().check(appImpl)
        )
    }

    @Test
    fun GIVEN_concepts_nested_to_two_and_three_levels_WHEN_checked_THEN_reports_only_the_third_level(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.shop.order.model/Order.kt", "class Order")
            .main("x.shop.order.line.model/Line.kt", "class Line")
            .main("x.shop.order.line.discount.model/Discount.kt", "class Discount")
            .main("x.shop.order.line.discount.rule.usecase/ApplyRuleUseCase.kt", "class ApplyRuleUseCase")
            .load(UnitKind.CONTEXT, rootPackage = "x.shop")

        assertEquals(
            listOf(
                "Move ApplyRuleUseCase out of 'order/line/discount/rule/usecase': a concept holds at most one " +
                    "sub-concept, a path reads <unit root>/<concept>/<sub-concept>/<kind> " +
                    "(arch-package.md, Concepts and kinds).",
                "Move Discount out of 'order/line/discount/model': a concept holds at most one sub-concept, a " +
                    "path reads <unit root>/<concept>/<sub-concept>/<kind> (arch-package.md, Concepts and kinds)."
            ),
            KindShape().check(sources).map(Violation::message).sorted()
        )
    }

    @Test
    fun GIVEN_technology_unit_with_implementations_in_a_third_concept_level_WHEN_checked_THEN_reports_them(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.data.exposed.rating/ExposedRatingRepository.kt", "class ExposedRatingRepository")
            .main("x.data.exposed.rating.history/ExposedHistoryRepository.kt", "class ExposedHistoryRepository")
            .main("x.data.exposed.rating.history.entry/ExposedEntryRepository.kt", "class ExposedEntryRepository")
            .load(UnitKind.TECHNOLOGY, rootPackage = "x.data.exposed")

        assertEquals(
            listOf("ExposedEntryRepository"),
            KindShape().check(sources).map(Violation::subject)
        )
    }
}

