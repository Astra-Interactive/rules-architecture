@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.konsist.check.placement.konsist

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.model.SourceTree
import java.io.File
import kotlin.test.assertEquals

internal class UtilSubjectAgreementTest {

    @Test
    fun GIVEN_extension_receivers_WHEN_util_shape_names_the_file_THEN_util_file_name_accepts_that_name(
        @TempDir
        directory: File
    ) {
        val receivers = listOf(
            "Coloring",
            "Coloring?",
            "List<Coloring>",
            "Set<Coloring>?",
            "Flow<Coloring>",
            "StateFlow<Coloring>",
            "Array<out Coloring>",
            "((Coloring) -> Unit)",
            "Map<String, Coloring>",
            "MutableMap<Int, Coloring>",
            "List<List<Coloring>>",
            "Flow<List<Coloring>>",
            "List<*>",
            "<T> List<T>",
            "<T> Set<T>?",
            "<T> ((T) -> Unit)",
            "<T> Flow<List<T>>",
            "<T : Comparable<T>> T",
            "<T : Comparable<T>> T?",
            "<T> T",
            "<T : Comparable<T>> List<T>",
            "<T> Array<out T>",
            "MutableList<in Coloring>",
            "(() -> Unit)",
            "(suspend () -> Unit)",
            "(@Composable () -> Unit)",
            "(() -> Coloring)",
            "(Coloring.() -> Unit)",
            "((Coloring, Int) -> Unit)",
            "(((x: Coloring) -> Unit) -> Unit)",
            "((List<(x: Int) -> Unit>) -> Unit)",
            "List<(x: Int) -> Unit>",
            "List<() -> Unit>",
            "List<(Coloring) -> Unit>",
            "(((Coloring) -> Unit)?)",
            "(@Deprecated(\"old\") () -> Unit)",
            "(@Foo(1) (Coloring) -> Unit)",
            "(@Foo(\"a)b\", 2) (Coloring) -> Unit)",
            "(@field:Ann (Coloring) -> Unit)",
            "(@[Foo Bar(1)] (Coloring) -> Unit)",
            "(context(Foo) (Coloring) -> Unit)",
            "(context(Foo, Bar) Coloring.() -> Unit)",
            "List<@Foo out Coloring>",
            "(Coloring?.() -> Unit)",
            "<T> (T?.() -> Unit)",
            "<T : (Int) -> Unit> T",
            "<T : @Foo Bar> T",
            "<T : Map<String, Int>, U : Number> U"
        )

        receivers.forEachIndexed { index, receiver ->
            val extension = "fun $receiver.act(): Int = 0"
            val outside = SourceTree(File(directory, "outside$index"))
                .main(
                    "x.gui.bukkit.placeholder.model",
                    "Coloring.kt",
                    "class Coloring\n\n$extension"
                )
                .load(UnitKind.CONTEXT, rootPackage = "x.gui.bukkit")
            val fileName = UtilShape().check(outside)
                .single()
                .message
                .substringAfterLast("→ util/")
                .substringBefore(" of the level")
            val inside = SourceTree(File(directory, "inside$index"))
                .main(
                    "x.gui.bukkit.placeholder.util",
                    fileName,
                    extension
                )
                .load(UnitKind.CONTEXT, rootPackage = "x.gui.bukkit")

            assertEquals(emptyList(), UtilFileName().check(inside), "$receiver in $fileName")
        }
    }

    @Test
    fun GIVEN_function_type_and_map_receivers_WHEN_the_file_has_another_name_THEN_util_file_name_suggests_the_subject(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main(
                "x.gui.bukkit.placeholder.util",
                "OrderExt.kt",
                "fun ((Coloring) -> Unit).runFor(coloring: Coloring) = invoke(coloring)"
            )
            .main(
                "x.gui.bukkit.price.util",
                "StringExt.kt",
                "fun Map<String, Price>.total(): Int = 0"
            )
            .load(UnitKind.CONTEXT, rootPackage = "x.gui.bukkit")

        assertEquals(
            listOf(
                "Rename OrderExt.kt to ColoringExt.kt: a util file of Coloring extensions is named after its " +
                    "receiver.",
                "Rename StringExt.kt to MapExt.kt: a util file of Map extensions is named after its receiver."
            ),
            UtilFileName().check(sources).map { violation -> violation.message }.sorted()
        )
    }
}
