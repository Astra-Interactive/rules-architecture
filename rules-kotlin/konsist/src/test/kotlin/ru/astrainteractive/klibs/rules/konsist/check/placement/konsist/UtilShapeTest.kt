@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.konsist.check.placement.konsist

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.konsist.UnitSources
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
            .load(UnitKind.CONTEXT, rootPackage = "x.command")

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
            .load(UnitKind.CONTEXT, rootPackage = "x.gui.bukkit")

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
            .load(UnitKind.CONTEXT, rootPackage = "x.gui.bukkit")

        assertEquals(
            listOf("Collection.findByRating"),
            UtilShape().check(sources).map(Violation::subject)
        )
    }

    @Test
    fun GIVEN_extensions_on_plain_collection_and_function_receivers_WHEN_reported_THEN_name_the_file_after_the_subject(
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

                fun List<Coloring>.findByRating(rating: Int): Coloring? = firstOrNull()

                fun ((Coloring) -> Unit).runFor(coloring: Coloring) = invoke(coloring)
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.gui.bukkit")

        val destinations = UtilShape()
            .check(sources)
            .map { violation -> violation.message.substringAfterLast("→ ").substringBefore(" of the level") }
            .sorted()

        assertEquals(
            listOf(
                "util/ColoringExt.kt",
                "util/ColoringExt.kt",
                "util/ColoringExt.kt"
            ),
            destinations
        )
    }

    @Test
    fun GIVEN_extensions_on_map_receivers_WHEN_reported_THEN_name_the_file_after_the_map_not_a_type_argument(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.placeholder.model",
                "Coloring.kt",
                """
                class Coloring(val rating: Int)

                fun Map<String, Coloring>.findByName(name: String): Coloring? = get(name)

                fun MutableMap<Int, Coloring>.register(coloring: Coloring) = Unit
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.gui.bukkit")

        val destinations = UtilShape()
            .check(sources)
            .map { violation -> violation.message.substringAfterLast("→ ").substringBefore(" of the level") }
            .sorted()

        assertEquals(
            listOf(
                "util/MapExt.kt",
                "util/MutableMapExt.kt"
            ),
            destinations
        )
    }

    @Test
    fun GIVEN_type_parameters_stars_and_nested_containers_WHEN_reported_THEN_name_the_innermost_concrete_subject(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.placeholder.model",
                "Coloring.kt",
                """
                class Coloring(val rating: Int)

                fun <T> List<T>.second(): T = get(1)

                fun List<*>.firstOrNone(): Any? = firstOrNull()

                fun <T> Flow<List<T>>.flatten(): Int = 0

                fun Flow<List<Coloring>>.latest(): Int = 0

                fun List<List<Coloring>>.total(): Int = 0

                fun <T> ((T) -> Unit).runWith(value: T) = invoke(value)
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.gui.bukkit")

        val destinations = UtilShape()
            .check(sources)
            .map { violation ->
                val destination = violation.message.substringAfterLast("→ ").substringBefore(" of the level")
                "${violation.subject.substringAfterLast('.')}: $destination"
            }
            .sorted()

        assertEquals(
            listOf(
                "firstOrNone: util/ListExt.kt",
                "flatten: util/ListExt.kt",
                "latest: util/ColoringExt.kt",
                "runWith: util/FunctionExt.kt",
                "second: util/ListExt.kt",
                "total: util/ColoringExt.kt"
            ),
            destinations
        )
    }

    @Test
    fun GIVEN_bare_type_parameter_receivers_WHEN_reported_THEN_name_the_first_upper_bound_or_any(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.placeholder.model",
                "Coloring.kt",
                """
                class Coloring(val rating: Int)

                fun <T : Comparable<T>> T.clampTo(low: T, high: T): T = this

                fun <T : Comparable<T>> T?.orLow(low: T): T = low

                fun <T> T.tap(): T = this

                fun <T> T?.orNothing(): Int = 0

                inline fun <reified T : Comparable<T>> List<T>.top(): T = first()

                fun <T> Array<out T>.pick(): T = first()

                fun <T : Comparable<T>> Array<out T>.biggest(): T = first()

                fun MutableList<in Coloring>.register(coloring: Coloring) = Unit
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.gui.bukkit")

        val destinations = UtilShape()
            .check(sources)
            .map { violation ->
                val destination = violation.message.substringAfterLast("→ ").substringBefore(" of the level")
                "${violation.subject.substringAfterLast('.')}: $destination"
            }
            .sorted()

        assertEquals(
            listOf(
                "biggest: util/ArrayExt.kt",
                "clampTo: util/ComparableExt.kt",
                "orLow: util/ComparableExt.kt",
                "orNothing: util/AnyExt.kt",
                "pick: util/ArrayExt.kt",
                "register: util/ColoringExt.kt",
                "tap: util/AnyExt.kt",
                "top: util/ListExt.kt"
            ),
            destinations
        )
    }

    @Test
    fun GIVEN_function_type_receivers_WHEN_reported_THEN_name_the_first_parameter_type_or_function(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.placeholder.model",
                "Coloring.kt",
                """
                class Coloring(val rating: Int)

                fun (() -> Unit).retry() = Unit

                fun (suspend () -> Unit).retrySuspending() = Unit

                fun (() -> Coloring).produce() = Unit

                fun (@Composable () -> Unit).wrap() = Unit

                fun ((Coloring) -> Unit).runFor(coloring: Coloring) = invoke(coloring)

                fun (Coloring.() -> Unit).configure(coloring: Coloring) = coloring.invoke()

                fun (suspend Coloring.() -> Unit).configureSuspending() = Unit

                fun ((Coloring, Int) -> Unit).runWithRating() = Unit

                fun (@Composable (Coloring) -> Unit).render() = Unit
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.gui.bukkit")

        val destinations = UtilShape()
            .check(sources)
            .map { violation ->
                val destination = violation.message.substringAfterLast("→ ").substringBefore(" of the level")
                "${violation.subject.substringAfterLast('.')}: $destination"
            }
            .sorted()

        assertEquals(
            listOf(
                "configure: util/ColoringExt.kt",
                "configureSuspending: util/ColoringExt.kt",
                "produce: util/FunctionExt.kt",
                "render: util/ColoringExt.kt",
                "retry: util/FunctionExt.kt",
                "retrySuspending: util/FunctionExt.kt",
                "runFor: util/ColoringExt.kt",
                "runWithRating: util/ColoringExt.kt",
                "wrap: util/FunctionExt.kt"
            ),
            destinations
        )
    }

    @Test
    fun GIVEN_nested_function_types_containers_of_them_and_where_bounds_WHEN_reported_THEN_name_the_inner_subject(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.placeholder.model",
                "Coloring.kt",
                """
                class Coloring(val rating: Int)

                fun (((x: Coloring) -> Unit) -> Unit).wrap() = Unit

                fun ((List<(x: Int) -> Unit>) -> Unit).applyAll() = Unit

                fun List<(x: Int) -> Unit>.runInts() = Unit

                fun List<() -> Unit>.runAll() = Unit

                fun List<(Coloring) -> Unit>.runColorings() = Unit

                fun (((Coloring) -> Unit)?).orNoop() = Unit

                fun <T> T.clampWhere(): T where T : Coloring, T : Comparable<T> = this

                fun <T> List<T>.firstWhere(): T where T : Coloring = first()
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.gui.bukkit")

        val destinations = UtilShape()
            .check(sources)
            .map { violation ->
                val destination = violation.message.substringAfterLast("→ ").substringBefore(" of the level")
                "${violation.subject.substringAfterLast('.')}: $destination"
            }
            .sorted()

        assertEquals(
            listOf(
                "applyAll: util/IntExt.kt",
                "clampWhere: util/ColoringExt.kt",
                "firstWhere: util/ListExt.kt",
                "orNoop: util/ColoringExt.kt",
                "runAll: util/FunctionExt.kt",
                "runColorings: util/ColoringExt.kt",
                "runInts: util/IntExt.kt",
                "wrap: util/ColoringExt.kt"
            ),
            destinations
        )
    }

    @Test
    fun GIVEN_annotations_with_arguments_and_use_site_targets_WHEN_reported_THEN_name_the_annotated_type_subject(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.placeholder.model",
                "Coloring.kt",
                """
                class Coloring(val rating: Int)

                fun (@Deprecated("old") () -> Unit).old() = Unit

                fun (@Suppress("x") (Coloring) -> Unit).quiet() = Unit

                fun (@Foo(1) (Coloring) -> Unit).counted() = Unit

                fun (@Foo("a)b", 2) (Coloring) -> Unit).tricky() = Unit

                fun (@field:Ann (Coloring) -> Unit).targeted() = Unit

                fun (@kotlin.Deprecated("x") (Coloring) -> Unit).qualified() = Unit

                fun (@Foo(bar = Bar(1)) (Coloring) -> Unit).nested() = Unit

                fun List<@Foo(1) (Coloring) -> Unit>.each() = Unit

                fun (@Composable @Foo(1) suspend (Coloring) -> Unit).stacked() = Unit
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.gui.bukkit")

        val destinations = UtilShape()
            .check(sources)
            .map { violation ->
                val destination = violation.message.substringAfterLast("→ ").substringBefore(" of the level")
                "${violation.subject.substringAfterLast('.')}: $destination"
            }
            .sorted()

        assertEquals(
            listOf(
                "counted: util/ColoringExt.kt",
                "each: util/ColoringExt.kt",
                "nested: util/ColoringExt.kt",
                "old: util/FunctionExt.kt",
                "qualified: util/ColoringExt.kt",
                "quiet: util/ColoringExt.kt",
                "stacked: util/ColoringExt.kt",
                "targeted: util/ColoringExt.kt",
                "tricky: util/ColoringExt.kt"
            ),
            destinations
        )
    }

    @Test
    fun GIVEN_receiver_with_no_valid_subject_name_WHEN_reported_THEN_falls_back_to_the_receiver_name_or_names_no_file(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.placeholder.model",
                "Coloring.kt",
                """
                class Coloring(val rating: Int)

                fun `Foo Bar`.spaced() = Unit

                fun `in`.keyword() = Unit

                fun `out`.otherKeyword() = Unit

                fun List<`Foo Bar`>.spacedElement() = Unit

                fun (@Foo(1) (`Foo Bar`) -> Unit).spacedParameter() = Unit

                fun Set<`in`>.keywordElement() = Unit
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.gui.bukkit")

        assertEquals(
            listOf(
                "keyword: util",
                "keywordElement: util/SetExt.kt",
                "otherKeyword: util",
                "spaced: util",
                "spacedElement: util/ListExt.kt",
                "spacedParameter: util"
            ),
            reportDestinations(sources)
        )
    }

    @Test
    fun GIVEN_non_code_inside_the_receiver_WHEN_reported_THEN_ignores_strings_chars_raw_strings_and_comments(
        @TempDir
        directory: File
    ) {
        val quotes = "\"\"\""
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.placeholder.model",
                "Coloring.kt",
                """
                class Coloring(val rating: Int)

                fun (@Foo('(') (Coloring) -> Unit).charParenthesis() = Unit

                fun (@Foo(${quotes}a"b)${quotes}) (Coloring) -> Unit).rawString() = Unit

                fun (
                    // a comment (with an open parenthesis
                    @Foo(1) /* and ) a closing one */ (Coloring) -> Unit
                ).commented() = Unit
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.gui.bukkit")

        assertEquals(
            listOf(
                "charParenthesis: util/ColoringExt.kt",
                "commented: util/ColoringExt.kt",
                "rawString: util/ColoringExt.kt"
            ),
            reportDestinations(sources)
        )
    }

    @Test
    fun GIVEN_modifiers_in_any_order_WHEN_reported_THEN_skips_annotations_variance_multi_annotations_and_context(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.placeholder.model",
                "Coloring.kt",
                """
                class Coloring(val rating: Int)

                fun List<@Foo Coloring>.annotatedOnly() = Unit

                fun Array<out @Foo Coloring>.varianceFirst() = Unit

                fun (@[Foo Bar(1)] (Coloring) -> Unit).multiAnnotation() = Unit

                fun (context(Foo) (Coloring) -> Unit).contextParameter() = Unit

                fun (context(Foo, Bar) Coloring.() -> Unit).contextReceiver() = Unit

                fun (context(Foo) () -> Unit).contextOnly() = Unit
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.gui.bukkit")

        assertEquals(
            listOf(
                "annotatedOnly: util/ColoringExt.kt",
                "contextOnly: util/FunctionExt.kt",
                "contextParameter: util/ColoringExt.kt",
                "contextReceiver: util/ColoringExt.kt",
                "multiAnnotation: util/ColoringExt.kt",
                "varianceFirst: util/ColoringExt.kt"
            ),
            reportDestinations(sources)
        )
    }

    @Test
    fun GIVEN_modifier_words_as_parameter_names_WHEN_reported_THEN_names_the_file_after_the_parameter_type(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.placeholder.model",
                "Coloring.kt",
                """
                class Coloring(val rating: Int)

                fun ((suspend: Coloring) -> Unit).namedSuspend() = Unit

                fun ((out: Coloring) -> Unit).namedOut() = Unit
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.gui.bukkit")

        assertEquals(
            listOf(
                "namedOut: util/ColoringExt.kt",
                "namedSuspend: util/ColoringExt.kt"
            ),
            reportDestinations(sources)
        )
    }

    @Test
    fun GIVEN_unicode_dollar_and_backticked_names_WHEN_reported_THEN_names_the_file_after_them(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.placeholder.model",
                "Coloring.kt",
                """
                class Coloring(val rating: Int)

                class Игрок

                fun Игрок.cyrillic() = Unit

                fun `Coloring`.backticked() = Unit

                fun List<`Coloring`>.backtickedElement() = Unit

                fun `Foo${'$'}Bar`.dollar() = Unit
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.gui.bukkit")

        assertEquals(
            listOf(
                "backticked: util/ColoringExt.kt",
                "backtickedElement: util/ColoringExt.kt",
                "cyrillic: util/ИгрокExt.kt",
                "dollar: util/Foo${'$'}BarExt.kt"
            ),
            reportDestinations(sources)
        )
    }

    @Test
    fun GIVEN_nullable_receiver_of_a_function_type_WHEN_reported_THEN_reads_it_as_the_receiver(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.placeholder.model",
                "Coloring.kt",
                """
                class Coloring(val rating: Int)

                fun (Coloring?.() -> Unit).nullable() = Unit

                fun <T> (T?.() -> Unit).typeParameter() = Unit

                fun <T : Comparable<T>> (T?.() -> Unit).boundedTypeParameter() = Unit
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.gui.bukkit")

        assertEquals(
            listOf(
                "boundedTypeParameter: util/FunctionExt.kt",
                "nullable: util/ColoringExt.kt",
                "typeParameter: util/FunctionExt.kt"
            ),
            reportDestinations(sources)
        )
    }

    @Test
    fun GIVEN_where_clause_after_defaults_and_names_WHEN_reported_THEN_reads_the_bound_of_the_clause(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.placeholder.model",
                "Coloring.kt",
                """
                class Coloring(val rating: Int)

                fun <T> T.defaultLambda(block: () -> Unit = { }) where T : Comparable<T> = Unit

                fun <T> T.whereParameter(where: String = "x") where T : Number = Unit

                fun <T> T.where(limit: Int) where T : Number = Unit

                fun <T> T.comparison(flag: Boolean = 1 < 2) where T : Number = Unit

                fun <T> T.blockBody(): List<T> where T : Number {
                    return emptyList()
                }

                fun <T> T.functionReturn(): () -> Unit where T : Number = {}

                fun <T> T.firstBoundOnly(): Int where T : Comparable<T>, T : Number = 0
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.gui.bukkit")

        assertEquals(
            listOf(
                "blockBody: util/NumberExt.kt",
                "comparison: util/NumberExt.kt",
                "defaultLambda: util/ComparableExt.kt",
                "firstBoundOnly: util/ComparableExt.kt",
                "functionReturn: util/NumberExt.kt",
                "where: util/NumberExt.kt",
                "whereParameter: util/NumberExt.kt"
            ),
            reportDestinations(sources)
        )
    }

    @Test
    fun GIVEN_bounds_of_any_type_WHEN_reported_THEN_inline_and_where_forms_give_the_same_subject(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.placeholder.model",
                "Coloring.kt",
                """
                class Coloring(val rating: Int)

                fun <T : (Int) -> Unit> T.inlineFunction() = Unit

                fun <T> T.whereFunction() where T : (Int) -> Unit = Unit

                fun <T : @Foo Bar> T.inlineAnnotated() = Unit

                fun <T> T.whereAnnotated() where T : @Foo Bar = Unit

                fun <T : List<Coloring>> T.inlineContainer() = Unit

                fun <T> T.whereContainer() where T : List<Coloring> = Unit

                fun <T : Map<String, Int>, U : Number> U.secondParameter() = Unit

                inline fun <reified T : Number> T.reified() = Unit
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.gui.bukkit")

        assertEquals(
            listOf(
                "inlineAnnotated: util/BarExt.kt",
                "inlineContainer: util/ColoringExt.kt",
                "inlineFunction: util/IntExt.kt",
                "reified: util/NumberExt.kt",
                "secondParameter: util/NumberExt.kt",
                "whereAnnotated: util/BarExt.kt",
                "whereContainer: util/ColoringExt.kt",
                "whereFunction: util/IntExt.kt"
            ),
            reportDestinations(sources)
        )
    }

    private fun reportDestinations(sources: UnitSources): List<String> {
        return UtilShape()
            .check(sources)
            .map { violation ->
                val destination = violation.message.substringAfterLast("→ ").substringBefore(" of the level")
                "${violation.subject.substringAfterLast('.')}: $destination"
            }
            .sorted()
    }

    @Test
    fun GIVEN_slot_listed_as_an_extension_kind_WHEN_checked_THEN_accepts_its_extensions_only(
        @TempDir
        directory: File
    ) {
        val vocabulary = Vocabulary(
            entryPointWords = emptySet(),
            technologyWords = emptySet(),
            pluralConcepts = emptySet(),
            platformClasses = emptySet(),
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
                UnitKind.CONTEXT,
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
            .load(UnitKind.CONTEXT, rootPackage = "x.offer")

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
            .load(UnitKind.CONTEXT, rootPackage = "x.offer")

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
            .load(UnitKind.CONTEXT, rootPackage = "x.offer")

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
            .load(UnitKind.CONTEXT, rootPackage = "x.vote")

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
            .load(UnitKind.CONTEXT, rootPackage = "x.vote")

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
            .load(UnitKind.CONTEXT, rootPackage = "x.vote")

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
            .load(UnitKind.CONTEXT, rootPackage = "x.gui.bukkit")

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
            .load(UnitKind.CONTEXT, rootPackage = "x.offer")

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
            .load(UnitKind.CONTEXT, rootPackage = "x.offer")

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
            .load(UnitKind.CONTEXT, rootPackage = "x.offer")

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
            .load(UnitKind.CONTEXT, rootPackage = "x.offer")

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
            .load(UnitKind.CONTEXT, rootPackage = "x.offer")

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
}
