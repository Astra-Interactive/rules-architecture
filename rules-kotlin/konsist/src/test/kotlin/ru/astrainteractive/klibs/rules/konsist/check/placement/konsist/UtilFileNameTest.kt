@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.konsist.check.placement.konsist

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.model.SourceTree
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import java.io.File
import kotlin.test.assertEquals

internal class UtilFileNameTest {

    @Test
    fun GIVEN_misnamed_util_files_WHEN_checked_THEN_reports_each(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("com.example.jail.util/Inmates.kt", "fun JailInmate.isSentenceOver(): Boolean = true")
            .main("com.example.jail.model/Utils.kt", "fun format(): String = \"\"")
            .load(UnitKind.CONTEXT, rootPackage = "com.example")

        val messages = UtilFileName().check(sources).map(Violation::message).sorted()

        assertEquals(
            listOf(
                "Rename Inmates.kt to JailInmateExt.kt: a util file of JailInmate extensions is named after its " +
                    "receiver.",
                "Rename Utils.kt after what its functions do, or <Subject>Ext.kt for extensions.",
            ),
            messages
        )
    }

    @Test
    fun GIVEN_util_files_named_after_their_subject_WHEN_checked_THEN_reports_nothing(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("com.example.jail.util/JailInmateExt.kt", "fun JailInmate.isSentenceOver(): Boolean = true")
            .main(
                "com.example.jail.util/TransferLimit.kt",
                """
                fun isWithinLimit(limit: Int): Boolean = true

                fun Transfer.isLarge(): Boolean = true
                """
            )
            .main(
                "com.example.jail.util/DurationFormat.kt",
                """
                fun Duration.format(): String = ""

                fun Instant.format(): String = ""
                """
            )
            .main("com.example.jail.util/Constants.kt", "val LIMIT = 1")
            .main("com.example.jail.model/Inmates.kt", "fun JailInmate.isSentenceOver(): Boolean = true")
            .load(UnitKind.CONTEXT, rootPackage = "com.example")

        assertEquals(emptyList(), UtilFileName().check(sources))
    }

    @Test
    fun GIVEN_extensions_of_a_nested_type_WHEN_checked_THEN_accepts_its_outer_full_or_inner_name(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("com.example.tag.util/TagDTOExt.kt", "fun TagDTO.Real.toTagContent(): String = \"\"")
            .main("com.example.word.util/WordDTORealExt.kt", "fun WordDTO.Real?.toWordContent(): String = \"\"")
            .main("com.example.lesson.util/RealExt.kt", "fun TagDTO.Real.toLessonTag(): String = \"\"")
            .load(UnitKind.CONTEXT, rootPackage = "com.example")

        assertEquals(emptyList(), UtilFileName().check(sources))
    }

    @Test
    fun GIVEN_one_receivers_extensions_split_by_subject_into_qualified_files_WHEN_checked_THEN_reports_nothing(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "com.example.text.util/StringFormatExt.kt",
                """
                fun String.toSlug(): String = this

                fun String.toTitle(): String = this

                fun String.toTag(): String = this
                """
            )
            .main(
                "com.example.text.util/StringParseExt.kt",
                """
                fun String.toVersion(): Int = 0

                fun String.toDuration(): Int = 0

                fun String.toId(): Int = 0
                """
            )
            .main("com.example.tag.util/TagDTOParseExt.kt", "fun TagDTO.Real.toTagContent(): String = \"\"")
            .main("com.example.tag.util/RealFormatExt.kt", "fun TagDTO.Real.toLabel(): String = \"\"")
            .main("com.example.tag.util/TagDTORealMapExt.kt", "fun TagDTO.Real.toMap(): String = \"\"")
            .load(UnitKind.CONTEXT, rootPackage = "com.example")

        assertEquals(emptyList(), UtilFileName().check(sources))
    }

    @Test
    fun GIVEN_qualified_file_holding_another_receiver_or_an_unrelated_name_WHEN_checked_THEN_reports_it(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("com.example.text.util/StringParseExt.kt", "fun Int.toVersion(): Int = 0")
            .main("com.example.text.util/StringsExt.kt", "fun String.toSlug(): String = this")
            .main("com.example.text.util/StringParse.kt", "fun String.toId(): Int = 0")
            .load(UnitKind.CONTEXT, rootPackage = "com.example")

        assertEquals(
            listOf(
                "Rename StringParse.kt to StringExt.kt: a util file of String extensions is named after its " +
                    "receiver.",
                "Rename StringParseExt.kt to IntExt.kt: a util file of Int extensions is named after its receiver.",
                "Rename StringsExt.kt to StringExt.kt: a util file of String extensions is named after its " +
                    "receiver."
            ),
            UtilFileName().check(sources).map(Violation::message).sorted()
        )
    }

    @Test
    fun GIVEN_extensions_of_a_container_of_one_type_WHEN_named_after_the_element_or_the_container_THEN_reports_nothing(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("com.example.jail.util/JailInmateExt.kt", "fun List<JailInmate>.sentenced(): Int = 0")
            .main("com.example.jail.util/ListExt.kt", "fun List<JailInmate>.released(): Int = 0")
            .main("com.example.jail.util/JailInmateFormatExt.kt", "fun Set<JailInmate>.format(): String = \"\"")
            .main("com.example.jail.util/SetFormatExt.kt", "fun Set<JailInmate>.render(): String = \"\"")
            .main("com.example.price.util/PriceExt.kt", "fun Flow<Price>.total(): Int = 0")
            .main("com.example.price.util/StateFlowExt.kt", "fun StateFlow<Price>.latest(): Int = 0")
            .main("com.example.price.util/SequenceExt.kt", "fun Sequence<Price>?.sum(): Int = 0")
            .main("com.example.price.util/ArrayExt.kt", "fun Array<Price>.sumAll(): Int = 0")
            .load(UnitKind.CONTEXT, rootPackage = "com.example")

        assertEquals(emptyList(), UtilFileName().check(sources))
    }

    @Test
    fun GIVEN_container_and_element_extensions_mixed_in_one_file_WHEN_checked_THEN_only_the_element_name_fits(
        @TempDir
        directory: File
    ) {
        val mix = """
            fun List<JailInmate>.sentenced(): Int = 0

            fun JailInmate.isSentenceOver(): Boolean = true

            fun Collection<JailInmate>?.released(): Int = 0
            """
        val sources = SourceTree(directory)
            .main("com.example.jail.util/JailInmateExt.kt", mix)
            .main("com.example.order.util/OrderExt.kt", mix)
            .load(UnitKind.CONTEXT, rootPackage = "com.example")

        assertEquals(
            listOf(
                "Rename OrderExt.kt to JailInmateExt.kt: a util file of JailInmate extensions is named after its " +
                    "receiver."
            ),
            UtilFileName().check(sources).map(Violation::message)
        )
    }

    @Test
    fun GIVEN_extensions_of_a_container_in_a_file_named_after_another_type_WHEN_checked_THEN_suggests_the_element(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("com.example.jail.util/OrderExt.kt", "fun List<JailInmate>.sentenced(): Int = 0")
            .load(UnitKind.CONTEXT, rootPackage = "com.example")

        assertEquals(
            listOf(
                "Rename OrderExt.kt to JailInmateExt.kt: a util file of JailInmate extensions is named after its " +
                    "receiver."
            ),
            UtilFileName().check(sources).map(Violation::message)
        )
    }

    @Test
    fun GIVEN_extensions_of_one_container_over_two_element_types_WHEN_checked_THEN_only_the_container_name_fits(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "com.example.jail.util/JailInmateExt.kt",
                """
                fun List<JailInmate>.sentenced(): Int = 0

                fun List<Price>.total(): Int = 0
                """
            )
            .main(
                "com.example.price.util/ListExt.kt",
                """
                fun List<JailInmate>.sentenced(): Int = 0

                fun List<Price>.total(): Int = 0
                """
            )
            .load(UnitKind.CONTEXT, rootPackage = "com.example")

        assertEquals(
            listOf(
                "Rename JailInmateExt.kt to ListExt.kt: a util file of List extensions is named after its receiver."
            ),
            UtilFileName().check(sources).map(Violation::message)
        )
    }

    @Test
    fun GIVEN_container_of_a_type_parameter_WHEN_checked_THEN_the_container_is_the_subject_never_the_parameter(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "com.example.collection.util/CollectionExt.kt",
                """
                fun <T> List<T>.second(): T = get(1)

                fun <T> Set<T>.second(): T = first()
                """
            )
            .main("com.example.collection.util/ListExt.kt", "fun <T> List<T>.penultimate(): T = get(0)")
            .main("com.example.collection.util/OtherExt.kt", "fun <T> List<T>.x(): T = get(0)")
            .load(UnitKind.CONTEXT, rootPackage = "com.example")

        assertEquals(
            listOf(
                "Rename OtherExt.kt to ListExt.kt: a util file of List extensions is named after its receiver."
            ),
            UtilFileName().check(sources).map(Violation::message)
        )
    }

    @Test
    fun GIVEN_bare_type_parameter_and_function_type_receivers_WHEN_checked_THEN_the_bound_or_the_first_parameter_names_it(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "com.example.number.util/ComparableExt.kt",
                """
                fun <T : Comparable<T>> T.clampTo(low: T, high: T): T = this

                fun <T : Comparable<T>> T?.orLow(low: T): T = low
                """
            )
            .main("com.example.number.util/OtherExt.kt", "fun <T : Comparable<T>> T.clampTo(low: T): T = this")
            .main("com.example.number.util/AnyExt.kt", "fun <T> T?.orNothing(): Int = 0")
            .main("com.example.number.util/UnboundedExt.kt", "fun <T> T.tapTwice(): T = this")
            .main("com.example.number.util/FunctionExt.kt", "fun (() -> Unit).retry() = Unit")
            .main("com.example.number.util/RetryExt.kt", "fun (suspend () -> Unit).retry() = Unit")
            .main("com.example.number.util/ColoringExt.kt", "fun (Coloring.() -> Unit).configure() = Unit")
            .load(UnitKind.CONTEXT, rootPackage = "com.example")

        assertEquals(
            listOf(
                "Rename OtherExt.kt to ComparableExt.kt: a util file of Comparable extensions is named after its " +
                    "receiver.",
                "Rename RetryExt.kt to FunctionExt.kt: a util file of Function extensions is named after its " +
                    "receiver.",
                "Rename UnboundedExt.kt to AnyExt.kt: a util file of Any extensions is named after its receiver."
            ),
            UtilFileName().check(sources).map(Violation::message).sorted()
        )
    }

    @Test
    fun GIVEN_file_named_after_a_type_parameter_WHEN_checked_THEN_reports_it_and_suggests_the_bound_or_any(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("com.example.first.util/TExt.kt", "fun <T> T.tap(): T = this")
            .main("com.example.second.util/TExt.kt", "fun <T : Comparable<T>> T.clampTo(low: T): T = this")
            .load(UnitKind.CONTEXT, rootPackage = "com.example")

        assertEquals(
            listOf(
                "Rename TExt.kt to AnyExt.kt: a util file of Any extensions is named after its receiver.",
                "Rename TExt.kt to ComparableExt.kt: a util file of Comparable extensions is named after its " +
                    "receiver."
            ),
            UtilFileName().check(sources).map(Violation::message).sorted()
        )
    }

    @Test
    fun GIVEN_nested_containers_WHEN_checked_THEN_the_innermost_concrete_element_names_the_file(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("com.example.price.util/PriceExt.kt", "fun List<List<Price>>.total(): Int = 0")
            .main("com.example.price.util/PriceLatestExt.kt", "fun Flow<List<Price>>.latest(): Int = 0")
            .main("com.example.price.util/OrderExt.kt", "fun List<List<Price>>.sum(): Int = 0")
            .load(UnitKind.CONTEXT, rootPackage = "com.example")

        assertEquals(
            listOf(
                "Rename OrderExt.kt to PriceExt.kt: a util file of Price extensions is named after its receiver."
            ),
            UtilFileName().check(sources).map(Violation::message)
        )
    }

    @Test
    fun GIVEN_extensions_of_a_nested_type_in_a_file_named_otherwise_WHEN_checked_THEN_suggests_the_outer_type(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("com.example.tag.util/Tags.kt", "fun com.example.tag.model.TagDTO.Real.toTagContent(): String = \"\"")
            .load(UnitKind.CONTEXT, rootPackage = "com.example")

        assertEquals(
            listOf(
                "Rename Tags.kt to TagDTOExt.kt: a util file of TagDTO.Real extensions is named after its receiver."
            ),
            UtilFileName().check(sources).map(Violation::message)
        )
    }

    @Test
    fun GIVEN_receiver_whose_subject_is_no_valid_name_WHEN_checked_THEN_judges_by_the_receiver_name_alone(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("com.example.jail.util/ListExt.kt", "fun List<`Foo Bar`>.sentenced(): Int = 0")
            .main("com.example.order.util/OrderExt.kt", "fun List<`Foo Bar`>.sentenced(): Int = 0")
            .main("com.example.first.util/BarExt.kt", "fun `Foo Bar`.broken(): Int = 0")
            .main("com.example.second.util/OtherExt.kt", "fun `Foo Bar`.broken(): Int = 0")
            .main("com.example.third.util/KeywordExt.kt", "fun `in`.broken(): Int = 0")
            .main("com.example.fourth.util/ParameterExt.kt", "fun (@Foo(1) (`Foo Bar`) -> Unit).broken(): Int = 0")
            .load(UnitKind.CONTEXT, rootPackage = "com.example")

        assertEquals(
            listOf(
                "Rename OrderExt.kt to ListExt.kt: a util file of List extensions is named after its receiver."
            ),
            UtilFileName().check(sources).map(Violation::message)
        )
    }

    @Test
    fun GIVEN_unicode_and_backticked_receivers_WHEN_checked_THEN_names_the_file_after_the_plain_name(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("com.example.first.util/ИгрокExt.kt", "fun Игрок.rating(): Int = 0")
            .main("com.example.second.util/CamelExt.kt", "fun `Camel`.rating(): Int = 0")
            .main("com.example.third.util/OtherExt.kt", "fun `Camel`.rating(): Int = 0")
            .load(UnitKind.CONTEXT, rootPackage = "com.example")

        assertEquals(
            listOf(
                "Rename OtherExt.kt to CamelExt.kt: a util file of Camel extensions is named after its receiver."
            ),
            UtilFileName().check(sources).map(Violation::message)
        )
    }

    @Test
    fun GIVEN_bounds_in_any_form_WHEN_checked_THEN_the_subject_of_the_bound_names_the_file(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("com.example.first.util/IntExt.kt", "fun <T : (Int) -> Unit> T.inline(): Int = 0")
            .main("com.example.second.util/IntExt.kt", "fun <T> T.where(): Int where T : (Int) -> Unit = 0")
            .main("com.example.third.util/BarExt.kt", "fun <T : @Foo Bar> T.annotated(): Int = 0")
            .main("com.example.fourth.util/OtherExt.kt", "fun <T> T.where(): Int where T : @Foo Bar = 0")
            .load(UnitKind.CONTEXT, rootPackage = "com.example")

        assertEquals(
            listOf(
                "Rename OtherExt.kt to BarExt.kt: a util file of Bar extensions is named after its receiver."
            ),
            UtilFileName().check(sources).map(Violation::message)
        )
    }
}
