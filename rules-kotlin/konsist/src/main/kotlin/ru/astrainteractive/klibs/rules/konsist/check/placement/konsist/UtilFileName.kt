package ru.astrainteractive.klibs.rules.konsist.check.placement.konsist

import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
import com.lemonappdev.konsist.api.declaration.KoFunctionDeclaration
import com.lemonappdev.konsist.api.declaration.type.KoTypeDeclaration
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.konsist.ArchitectureCheck
import ru.astrainteractive.klibs.rules.konsist.check.konsist.UnitSources
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import ru.astrainteractive.klibs.rules.konsist.check.model.util.baseName
import ru.astrainteractive.klibs.rules.konsist.check.model.util.findSubjectName
import ru.astrainteractive.klibs.rules.konsist.check.model.util.isSubjectName
import ru.astrainteractive.klibs.rules.konsist.check.model.util.typeParameterBounds
import ru.astrainteractive.klibs.rules.konsist.check.model.util.typePath
import ru.astrainteractive.klibs.rules.konsist.layout.model.Kind

/**
 * Reports a file named after nothing: in a `util` package, a file whose functions all extend one receiver type is
 * named `<Receiver>Ext.kt`, a nested receiver after its outermost type (`TagDTOExt.kt` for `TagDTO.Real`), its full
 * name (`TagDTORealExt.kt`) or its own (`RealExt.kt`), and a file split by subject from a larger one adds a
 * capitalized qualifier after the receiver (`StringFormatExt.kt`, `StringParseExt.kt`). Besides its own name a
 * receiver is named by the subject `UtilShape` suggests, the one `findSubject` derives: the innermost concrete
 * element of a collection or flow (`JailInmateExt.kt` for `List<JailInmate>`); the receiver of a function type, else
 * its first parameter type, `Function` when there is none or a type parameter comes first; the first upper bound of a
 * bare type parameter, `Any` when unbounded. A file mixing
 * `List<JailInmate>` and `JailInmate` extensions is one `JailInmate` family. A file named `Utils.kt`, `Helpers.kt`,
 * `Extensions.kt` or the like is reported anywhere. A subject that is no valid name (a keyword, or a name with a
 * space) falls back to the receiver's own name; a receiver with neither is judged by no name.
 */
internal class UtilFileName : ArchitectureCheck {
    override val unitKinds: Set<UnitKind> = UnitKind.entries.toSet()

    private fun isNamedAfter(baseName: String, receiverName: String): Boolean {
        if (baseName == receiverName + EXT_SUFFIX) return true
        if (!baseName.startsWith(receiverName) || !baseName.endsWith(EXT_SUFFIX)) return false
        val qualifier = baseName.removePrefix(receiverName).removeSuffix(EXT_SUFFIX)
        return qualifier.firstOrNull()?.isUpperCase() == true
    }

    private fun findReceiverPaths(
        function: KoFunctionDeclaration,
        receiverType: KoTypeDeclaration
    ): List<List<String>> {
        val typeParameters = function.typeParameterBounds
        val subject = receiverType.findSubjectName(typeParameters)?.let { name -> listOf(name) }
        if (receiverType.text.removeSuffix("?") in typeParameters) return listOfNotNull(subject)
        val literal = receiverType.typePath.takeIf { path -> path.isNotEmpty() && path.all(::isSubjectName) }
        return listOfNotNull(subject?.takeIf { path -> path != literal?.takeLast(1) }, literal)
    }

    private fun findExtensionFileMessage(file: KoFileDeclaration): String? {
        val functions = file.functions(includeNested = false, includeLocal = false)
        if (functions.isEmpty() || functions.any { function -> function.receiverType == null }) return null
        val family = functions.mapNotNull { function ->
            function.receiverType?.let { receiverType -> findReceiverPaths(function, receiverType) }
        }
            .reduce { common, paths -> common.filter { path -> path in paths } }
        if (family.isEmpty()) return null
        val receiverNames = family.flatMap { path -> listOf(path.first(), path.joinToString(""), path.last()) }
        if (receiverNames.any { name -> isNamedAfter(file.baseName, name) }) return null
        val receiver = family.first()
        return "Rename ${file.baseName}.kt to ${receiver.first()}$EXT_SUFFIX.kt: a util file of " +
            "${receiver.joinToString(".")} extensions is named after its receiver."
    }

    override fun check(sources: UnitSources): List<Violation> {
        return sources.mainFiles.mapNotNull { file ->
            val message = if (file.baseName in VAGUE_NAMES) {
                "Rename ${file.baseName}.kt after what its functions do, or <Subject>Ext.kt for extensions."
            } else if (sources.placementOf(file)?.kind == Kind.UTIL) {
                findExtensionFileMessage(file)
            } else {
                null
            }
            message?.let { text ->
                sources.createViolation(
                    RULE,
                    file,
                    file.baseName,
                    text
                )
            }
        }
    }

    private companion object {
        const val RULE = "UtilFileName"
        const val EXT_SUFFIX = "Ext"

        @JvmField
        val VAGUE_NAMES = setOf(
            "Utils",
            "Util",
            "Helpers",
            "Helper",
            "Extensions",
            "Ext",
            "Misc"
        )
    }
}
