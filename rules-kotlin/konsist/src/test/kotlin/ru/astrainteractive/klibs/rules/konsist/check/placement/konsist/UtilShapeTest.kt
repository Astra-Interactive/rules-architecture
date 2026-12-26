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

internal class UtilShapeTest {

    @Test
    fun GIVEN_types_in_util_and_extensions_elsewhere_WHEN_checked_THEN_reports_each(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.command.rating.util",
                "KPlayerExt.kt",
                "fun String.toPlayer(): String = this\n\nclass Formatter"
            )
            .main(
                "x.command.rating.util",
                "Holders.kt",
                "object Holder\n\ninterface Shape"
            )
            .main(
                "x.command.rating.model",
                "RatingCommand.kt",
                """
                class RatingCommand

                fun RatingCommand.isValid(): Boolean = true

                fun Int.clamp(): Int = this
                """
            )
            .main(
                "x.command.rating.command",
                "RatingExecutor.kt",
                "internal class RatingExecutor\n\nfun run() = Unit"
            )
            .main(
                "x.astrarating.other",
                "Outside.kt",
                "fun Int.outside(): Int = this"
            )
            .load(UnitKind.IMPL, rootPackage = "x.command")

        val subjects = UtilShape().check(sources).map(Violation::subject).sorted()

        assertEquals(
            listOf(
                "Formatter",
                "Holder",
                "Int.clamp",
                "RatingCommand.isValid",
                "Shape"
            ),
            subjects
        )
    }

    @Test
    fun GIVEN_extensions_in_entry_point_kinds_WHEN_checked_THEN_reports_all_but_private_ones_of_a_composable_file(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.slot",
                "RatingsSlot.kt",
                "internal fun SlotContext.ratingsSlot(): String = \"\""
            )
            .main(
                "x.gui.bukkit.composable",
                "CardComposable.kt",
                """
                import androidx.compose.ui.Modifier

                @Composable
                internal fun CardComposable() = Unit

                private fun Modifier.cardCanvas(): Modifier = this

                internal fun Modifier.sharedCanvas(): Modifier = this
                """
            )
            .main(
                "x.gui.bukkit.command",
                "RatingCommand.kt",
                "private fun KPlayer.toPlayerName(): String = name"
            )
            .load(UnitKind.IMPL, rootPackage = "x.gui.bukkit")

        assertEquals(
            listOf(
                "KPlayer.toPlayerName",
                "Modifier.sharedCanvas",
                "SlotContext.ratingsSlot"
            ),
            UtilShape().check(sources).map(Violation::subject).sorted()
        )
    }

    @Test
    fun GIVEN_rule_on_a_list_of_a_model_in_the_model_file_WHEN_checked_THEN_reports_it(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.placeholder.model",
                "Coloring.kt",
                """
                class Coloring(val rating: Int)

                fun Collection<Coloring>.findByRating(rating: Int): Coloring? = firstOrNull()
                """
            )
            .load(UnitKind.IMPL, rootPackage = "x.gui.bukkit")

        assertEquals(
            listOf("Collection.findByRating"),
            UtilShape().check(sources).map(Violation::subject)
        )
    }

    @Test
    fun GIVEN_slot_listed_as_an_extension_kind_WHEN_checked_THEN_accepts_its_extensions_only(
        @TempDir
        directory: File
    ) {
        val vocabulary = Vocabulary(
            entryPointWords = emptySet(),
            technologyWords = emptySet(),
            extensionKinds = setOf("slot"),
            roleKinds = emptySet()
        )
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.slot",
                "EventSlot.kt",
                "internal fun SlotContext.killEventSlot(): String = \"\""
            )
            .main(
                "x.gui.bukkit.command",
                "RatingCommand.kt",
                "private fun KPlayer.toPlayerName(): String = name"
            )
            .load(
                UnitKind.IMPL,
                rootPackage = "x.gui.bukkit",
                vocabulary = vocabulary
            )

        assertEquals(
            listOf("KPlayer.toPlayerName"),
            UtilShape().check(sources).map(Violation::subject)
        )
    }

    @Test
    fun GIVEN_private_composable_extensions_WHEN_receiver_belongs_to_project_THEN_requires_util(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.offer.model/Offer.kt", "data class Offer(val id: String)")
            .dependency("x.price.model/Price.kt", "data class Price(val amount: Int)")
            .main(
                "x.offer.composable/OfferComposable.kt",
                """
                import x.offer.model.Offer as Item
                import x.price.model.*
                import androidx.compose.ui.Modifier

                @Composable fun OfferComposable() = Unit
                private fun Item.title() = id
                private fun x.offer.model.Offer.subtitle() = id
                private fun Price.label() = amount.toString()
                private fun Modifier.card() = this
                private fun String.label() = this
                """
            )
            .load(UnitKind.IMPL, rootPackage = "x.offer")

        assertEquals(
            listOf(
                "Item.title",
                "Offer.subtitle",
                "Price.label",
                "String.label"
            ),
            UtilShape().check(sources).map(Violation::subject).sorted()
        )
    }

    @Test
    fun GIVEN_external_type_with_a_project_namesake_WHEN_imported_explicitly_THEN_keeps_private_extension(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.offer.model/Modifier.kt", "class Modifier")
            .main(
                "x.offer.composable/OfferComposable.kt",
                """
                import androidx.compose.ui.Modifier

                @Composable fun OfferComposable() = Unit
                private fun Modifier.card() = this
                """
            )
            .load(UnitKind.IMPL, rootPackage = "x.offer")

        assertEquals(emptyList(), UtilShape().check(sources))
    }

    @Test
    fun GIVEN_own_type_in_composable_package_WHEN_extended_privately_THEN_still_requires_util(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.offer.composable/Offer.kt", "class Offer")
            .main(
                "x.offer.composable/OfferComposable.kt",
                "@Composable fun OfferComposable() = Unit\nprivate fun Offer.title() = toString()"
            )
            .load(UnitKind.IMPL, rootPackage = "x.offer")

        assertEquals(listOf("Offer.title"), UtilShape().check(sources).map(Violation::subject))
    }

    @Test
    fun GIVEN_util_functions_taking_a_project_contract_WHEN_checked_THEN_reports_each_form(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.vote.vote.api/VoteRepository.kt", "interface VoteRepository")
            .main("x.vote.vote.model/Vote.kt", "data class Vote(val id: Int)")
            .dependency("x.data.dao.rating.api/RatingRepository.kt", "interface RatingRepository")
            .main(
                "x.vote.vote.util/VoteRepositoryExt.kt",
                """
                import x.vote.vote.api.VoteRepository
                import x.vote.vote.model.Vote

                fun VoteRepository.loadVotes(): List<Vote> = emptyList()

                fun countVotes(repository: VoteRepository?): Int = 0

                fun sumVotes(repositories: List<VoteRepository>): Int = 0
                """
            )
            .main(
                "x.vote.vote.util/RatingExt.kt",
                """
                import x.data.dao.rating.api.*

                fun isRated(repository: RatingRepository): Boolean = true

                fun isVoted(repository: x.vote.vote.api.VoteRepository): Boolean = true
                """
            )
            .load(UnitKind.IMPL, rootPackage = "x.vote")

        val violations = UtilShape().check(sources)

        assertEquals(
            listOf(
                "VoteRepository.loadVotes",
                "countVotes",
                "isRated",
                "isVoted",
                "sumVotes"
            ),
            violations.map(Violation::subject).sorted()
        )
        assertEquals(
            "Move countVotes out of util: a util function takes no contract (VoteRepository); a flow over a " +
                "contract is a use case, a single call is made by the caller (arch-package.md, Concepts and " +
                "kinds 3).",
            violations.first { violation -> violation.subject == "countVotes" }.message
        )
    }

    @Test
    fun GIVEN_util_functions_over_models_platform_and_library_types_WHEN_checked_THEN_reports_nothing(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.vote.vote.api/VoteRepository.kt", "interface VoteRepository")
            .main("x.vote.vote.model/Vote.kt", "data class Vote(val id: Int)")
            .main("x.vote.vote.model/Ballot.kt", "interface Ballot {\n    val id: Int\n}")
            .main(
                "x.vote.vote.util/VoteExt.kt",
                """
                import kotlinx.coroutines.flow.Flow
                import org.bukkit.entity.Player
                import x.vote.vote.model.Ballot
                import x.vote.vote.model.Vote

                fun Vote.isRecent(): Boolean = true

                fun Player.isVoter(votes: List<Vote>): Boolean = true

                fun Flow<Vote>.isEmpty(ballot: Ballot?): Boolean = true

                fun countVotes(repository: String): Int = 0
                """
            )
            .load(UnitKind.IMPL, rootPackage = "x.vote")

        assertEquals(emptyList(), UtilShape().check(sources))
    }

    @Test
    fun GIVEN_util_function_that_reads_a_top_level_property_of_a_plain_type_WHEN_checked_THEN_reports_nothing(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.vote.vote.api/VoteRepository.kt", "interface VoteRepository")
            .main(
                "x.vote.vote.util/VoteExt.kt",
                """
                private val limit: Int = 3

                fun countVotes(): Int = limit
                """
            )
            .load(UnitKind.IMPL, rootPackage = "x.vote")

        assertEquals(emptyList(), UtilShape().check(sources))
    }

    @Test
    fun GIVEN_extension_outside_util_WHEN_reported_THEN_offers_the_private_member_and_the_util_file(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.placeholder.model",
                "Coloring.kt",
                """
                class Coloring(val rating: Int)

                fun Coloring.isPositive(): Boolean = rating > 0
                """
            )
            .load(UnitKind.IMPL, rootPackage = "x.gui.bukkit")

        assertEquals(
            listOf(
                "Move the extension Coloring.isPositive: a step of its class → a private member of that class; " +
                    "a general operation → util/ColoringExt.kt of the level (arch-package.md, Files). The file " +
                    "is named after its subject: the receiver type, the element type of a collection or flow, or " +
                    "the first parameter type of a function type."
            ),
            UtilShape().check(sources).map(Violation::message)
        )
    }

    @Test
    fun GIVEN_private_drawing_and_layout_extensions_in_a_composable_file_WHEN_checked_THEN_reports_nothing(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.offer.model/Offer.kt", "data class Offer(val id: String)")
            .main(
                "x.offer.composable/OfferComposable.kt",
                """
                import androidx.compose.ui.Modifier
                import androidx.compose.ui.graphics.drawscope.DrawScope

                @Composable fun OfferComposable() = Unit
                private fun DrawScope.drawCardGlow(width: Float) = Unit
                private fun Modifier.cardCanvas(): Modifier = this
                private fun androidx.compose.ui.graphics.Color.dimmed() = this
                """
            )
            .load(UnitKind.IMPL, rootPackage = "x.offer")

        assertEquals(emptyList(), UtilShape().check(sources))
    }

    @Test
    fun GIVEN_private_general_operations_in_a_composable_file_WHEN_checked_THEN_reports_them_with_the_two_homes(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.offer.composable/OfferComposable.kt",
                """
                import androidx.compose.ui.Modifier
                import kotlin.time.Duration
                import x.offer.model.Offer

                @Composable fun OfferComposable() = Unit
                private fun String.toSlug() = this
                private fun Duration.format() = toString()
                private fun List<Int>.total() = sum()
                private fun java.time.Instant.stamp() = toString()
                private fun Offer.badge() = toString()
                private fun Modifier.card(): Modifier = this
                """
            )
            .main(
                "x.offer.model/Offer.kt",
                "class Offer"
            )
            .load(UnitKind.IMPL, rootPackage = "x.offer")

        val violations = UtilShape().check(sources)

        assertEquals(
            listOf(
                "Duration.format",
                "Instant.stamp",
                "List.total",
                "Offer.badge",
                "String.toSlug"
            ),
            violations.map(Violation::subject).sorted()
        )
        assertEquals(
            "Move the extension String.toSlug: a step of its class → a private member of that class; a general " +
                "operation → util/StringExt.kt of the level (arch-package.md, Files). The file is named after its " +
                "subject: the receiver type, the element type of a collection or flow, or the first parameter " +
                "type of a function type.",
            violations.first { violation -> violation.subject == "String.toSlug" }.message
        )
    }

    @Test
    fun GIVEN_receiver_resolved_through_a_compose_wildcard_import_WHEN_extended_privately_THEN_reports_nothing(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.offer.composable/OfferComposable.kt",
                """
                import androidx.compose.ui.*
                import org.jetbrains.compose.resources.*

                @Composable fun OfferComposable() = Unit
                private fun Modifier.card(): Modifier = this
                private fun DrawableResource.tinted() = this
                private fun String.toSlug() = this
                """
            )
            .load(UnitKind.IMPL, rootPackage = "x.offer")

        assertEquals(listOf("String.toSlug"), UtilShape().check(sources).map(Violation::subject))
    }

    @Test
    fun GIVEN_receiver_that_resolves_to_no_compose_package_WHEN_extended_privately_THEN_reports_it(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.offer.composable/Durations.kt",
                "import kotlin.time.Duration\n\ntypealias OfferDuration = Duration"
            )
            .main(
                "x.offer.composable/OfferComposable.kt",
                """
                import kotlin.time.*

                @Composable fun OfferComposable() = Unit
                private fun OfferDuration.format() = toString()
                private fun Duration.pretty() = toString()
                private fun Modifier.card(): Modifier = this
                """
            )
            .load(UnitKind.IMPL, rootPackage = "x.offer")

        assertEquals(
            listOf(
                "Duration.pretty",
                "Modifier.card",
                "OfferDuration.format"
            ),
            UtilShape().check(sources).map(Violation::subject).sorted()
        )
    }

    @Test
    fun GIVEN_extension_of_a_project_type_in_a_composable_file_WHEN_checked_THEN_sends_it_to_util_by_the_domain_rule(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.offer.model/Offer.kt", "data class Offer(val id: String)")
            .main(
                "x.offer.composable/OfferComposable.kt",
                """
                import x.offer.model.Offer

                @Composable fun OfferComposable() = Unit
                private fun Offer.title() = id
                internal fun Offer.subtitle() = id
                """
            )
            .load(UnitKind.IMPL, rootPackage = "x.offer")

        assertEquals(
            listOf(
                "Move the extension Offer.title to util/OfferExt.kt of the level: a function over a project type " +
                    "goes to util of the level by the domain rule, never into a composable file (compose.kt.md).",
                "Move the extension Offer.subtitle: a step of its class → a private member of that class; a " +
                    "general operation → util/OfferExt.kt of the level (arch-package.md, Files). The file is " +
                    "named after its subject: the receiver type, the element type of a collection or flow, or " +
                    "the first parameter type of a function type."
            ),
            UtilShape().check(sources).map(Violation::message)
        )
    }

    @Test
    fun GIVEN_extension_factory_in_decorator_package_WHEN_checked_THEN_reports_nothing(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("x.payment.offer.api/PaymentGateway.kt", "interface PaymentGateway")
            .main(
                "x.payment.offer.decorator/PaymentGatewayExt.kt",
                """
                import x.payment.offer.api.PaymentGateway

                fun PaymentGateway.withRetry(): PaymentGateway = this
                """
            )
            .load(UnitKind.IMPL, rootPackage = "x.payment")

        assertEquals(emptyList(), UtilShape().check(sources))
    }

    @Test
    fun GIVEN_extension_outside_util_in_published_library_WHEN_checked_THEN_reports_nothing(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.krate.storage.model/Krate.kt",
                """
                interface Krate<T>

                fun <T> Krate<T>.withDefault(value: T): Krate<T> = this
                """
            )
            .load(
                UnitKind.IMPL,
                rootPackage = "x.krate",
                publishedLibrary = true
            )

        assertEquals(emptyList(), UtilShape().check(sources))
    }
}
