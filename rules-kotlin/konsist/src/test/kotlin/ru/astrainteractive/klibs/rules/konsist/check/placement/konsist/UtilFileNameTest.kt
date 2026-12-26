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
    fun GIVEN_vague_file_names_anywhere_WHEN_checked_THEN_reports_each(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("com.example.jail.util/Utils.kt", "fun format(): String = \"\"")
            .main("com.example.jail.util/Util.kt", "fun parse(): String = \"\"")
            .main("com.example.jail.util/Helpers.kt", "fun help(): String = \"\"")
            .main("com.example.jail.util/Helper.kt", "fun assist(): String = \"\"")
            .main("com.example.jail.util/Extensions.kt", "fun String.trimAll(): String = this")
            .main("com.example.jail.util/Ext.kt", "fun Int.double(): Int = this * 2")
            .main("com.example.jail.util/Misc.kt", "fun misc(): Unit = Unit")
            .main("com.example.jail.model/Common.kt", "fun common(): Unit = Unit")
            .load(UnitKind.IMPL, rootPackage = "com.example")

        val messages = UtilFileName().check(sources).map(Violation::message).sorted()

        assertEquals(
            listOf(
                "Rename Common.kt after what its functions do, or <Subject>Ext.kt for extensions.",
                "Rename Ext.kt after what its functions do, or <Subject>Ext.kt for extensions.",
                "Rename Extensions.kt after what its functions do, or <Subject>Ext.kt for extensions.",
                "Rename Helper.kt after what its functions do, or <Subject>Ext.kt for extensions.",
                "Rename Helpers.kt after what its functions do, or <Subject>Ext.kt for extensions.",
                "Rename Misc.kt after what its functions do, or <Subject>Ext.kt for extensions.",
                "Rename Util.kt after what its functions do, or <Subject>Ext.kt for extensions.",
                "Rename Utils.kt after what its functions do, or <Subject>Ext.kt for extensions."
            ),
            messages
        )
    }

    @Test
    fun GIVEN_descriptive_util_file_names_WHEN_checked_THEN_reports_nothing(
        @TempDir
        directory: File
    ) {
        val sources = SourceTree(directory)
            .main("com.example.jail.util/JailInmateExt.kt", "fun JailInmate.isSentenceOver(): Boolean = true")
            .main("com.example.jail.util/Inmates.kt", "fun JailInmate.isReleased(): Boolean = false")
            .main("com.example.jail.util/OrderRules.kt", "fun String.toSlug(): String = this")
            .main("com.example.jail.util/StringParse.kt", "fun String.toId(): Int = 0")
            .main("com.example.jail.util/Constants.kt", "const val LIMIT = 1")
            .load(UnitKind.IMPL, rootPackage = "com.example")

        assertEquals(emptyList(), UtilFileName().check(sources))
    }
}
