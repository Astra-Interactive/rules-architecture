@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.konsist.check.placement.konsist

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.konsist.UnitSources
import ru.astrainteractive.klibs.rules.konsist.check.model.SourceTree
import java.io.File
import kotlin.test.assertEquals

internal class UtilShapeReceiverTest {

    @Test
    fun GIVEN_extensions_on_plain_collection_and_function_receivers_WHEN_reported_THEN_name_the_file_after_the_subject(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.placeholder.model/Coloring.kt",
                """
                class Coloring(val rating: Int)
                fun Coloring.isPositive(): Boolean = rating > 0
                fun List<Coloring>.findByRating(rating: Int): Coloring? = firstOrNull()
                fun ((Coloring) -> Unit).runFor(coloring: Coloring) = invoke(coloring)
                """
            )
            .load(UnitKind.IMPL, rootPackage = "x.gui.bukkit")

        val destinations = UtilShape()
            .check(sources)
            .map { violation -> violation.message.substringAfterLast("→ ").substringBefore(" of the level") }
            .sorted()

        assertEquals(
            listOf("util/ColoringExt.kt", "util/ColoringExt.kt", "util/ColoringExt.kt"),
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
                "x.gui.bukkit.placeholder.model/Coloring.kt",
                """
                class Coloring(val rating: Int)
                fun Map<String, Coloring>.findByName(name: String): Coloring? = get(name)
                fun MutableMap<Int, Coloring>.register(coloring: Coloring) = Unit
                """
            )
            .load(UnitKind.IMPL, rootPackage = "x.gui.bukkit")

        val destinations = UtilShape()
            .check(sources)
            .map { violation -> violation.message.substringAfterLast("→ ").substringBefore(" of the level") }
            .sorted()

        assertEquals(listOf("util/MapExt.kt", "util/MutableMapExt.kt"), destinations)
    }

    @Test
    fun GIVEN_type_parameters_stars_and_nested_containers_WHEN_reported_THEN_name_the_innermost_concrete_subject(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.placeholder.model/Coloring.kt",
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
            .load(UnitKind.IMPL, rootPackage = "x.gui.bukkit")

        assertEquals(
            listOf(
                "firstOrNone: util/ListExt.kt",
                "flatten: util/ListExt.kt",
                "latest: util/ColoringExt.kt",
                "runWith: util/FunctionExt.kt",
                "second: util/ListExt.kt",
                "total: util/ColoringExt.kt"
            ),
            reportDestinations(sources)
        )
    }

    @Test
    fun GIVEN_bare_type_parameter_receivers_WHEN_reported_THEN_name_the_first_upper_bound_or_any(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.placeholder.model/Coloring.kt",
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
            .load(UnitKind.IMPL, rootPackage = "x.gui.bukkit")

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
            reportDestinations(sources)
        )
    }

    @Test
    fun GIVEN_function_type_receivers_WHEN_reported_THEN_name_the_first_parameter_type_or_function(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.placeholder.model/Coloring.kt",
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
            .load(UnitKind.IMPL, rootPackage = "x.gui.bukkit")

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
            reportDestinations(sources)
        )
    }

    @Test
    fun GIVEN_nested_function_types_containers_of_them_and_where_bounds_WHEN_reported_THEN_name_the_inner_subject(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.placeholder.model/Coloring.kt",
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
            .load(UnitKind.IMPL, rootPackage = "x.gui.bukkit")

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
            reportDestinations(sources)
        )
    }

    @Test
    fun GIVEN_annotations_with_arguments_and_use_site_targets_WHEN_reported_THEN_name_the_annotated_type_subject(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.placeholder.model/Coloring.kt",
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
            .load(UnitKind.IMPL, rootPackage = "x.gui.bukkit")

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
            reportDestinations(sources)
        )
    }

    @Test
    fun GIVEN_receiver_with_no_valid_subject_name_WHEN_reported_THEN_falls_back_to_the_receiver_name_or_names_no_file(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.placeholder.model/Coloring.kt",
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
            .load(UnitKind.IMPL, rootPackage = "x.gui.bukkit")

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
                "x.gui.bukkit.placeholder.model/Coloring.kt",
                """
                class Coloring(val rating: Int)
                fun (@Foo('(') (Coloring) -> Unit).charParenthesis() = Unit
                fun (@Foo(${quotes}a"b)$quotes) (Coloring) -> Unit).rawString() = Unit
                fun (
                    // a comment (with an open parenthesis
                    @Foo(1) /* and ) a closing one */ (Coloring) -> Unit
                ).commented() = Unit
                """
            )
            .load(UnitKind.IMPL, rootPackage = "x.gui.bukkit")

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
                "x.gui.bukkit.placeholder.model/Coloring.kt",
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
            .load(UnitKind.IMPL, rootPackage = "x.gui.bukkit")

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
                "x.gui.bukkit.placeholder.model/Coloring.kt",
                """
                class Coloring(val rating: Int)
                fun ((suspend: Coloring) -> Unit).namedSuspend() = Unit
                fun ((out: Coloring) -> Unit).namedOut() = Unit
                """
            )
            .load(UnitKind.IMPL, rootPackage = "x.gui.bukkit")

        assertEquals(
            listOf("namedOut: util/ColoringExt.kt", "namedSuspend: util/ColoringExt.kt"),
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
                "x.gui.bukkit.placeholder.model/Coloring.kt",
                """
                class Coloring(val rating: Int)
                class Игрок
                fun Игрок.cyrillic() = Unit
                fun `Coloring`.backticked() = Unit
                fun List<`Coloring`>.backtickedElement() = Unit
                fun `Foo${'$'}Bar`.dollar() = Unit
                """
            )
            .load(UnitKind.IMPL, rootPackage = "x.gui.bukkit")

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
                "x.gui.bukkit.placeholder.model/Coloring.kt",
                """
                class Coloring(val rating: Int)
                fun (Coloring?.() -> Unit).nullable() = Unit
                fun <T> (T?.() -> Unit).typeParameter() = Unit
                fun <T : Comparable<T>> (T?.() -> Unit).boundedTypeParameter() = Unit
                """
            )
            .load(UnitKind.IMPL, rootPackage = "x.gui.bukkit")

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
                "x.gui.bukkit.placeholder.model/Coloring.kt",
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
            .load(UnitKind.IMPL, rootPackage = "x.gui.bukkit")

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
                "x.gui.bukkit.placeholder.model/Coloring.kt",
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
            .load(UnitKind.IMPL, rootPackage = "x.gui.bukkit")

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
}
