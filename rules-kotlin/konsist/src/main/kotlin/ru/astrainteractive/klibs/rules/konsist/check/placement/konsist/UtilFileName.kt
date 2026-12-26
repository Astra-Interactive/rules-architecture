package ru.astrainteractive.klibs.rules.konsist.check.placement.konsist

import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.konsist.ArchitectureCheck
import ru.astrainteractive.klibs.rules.konsist.check.konsist.UnitSources
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import ru.astrainteractive.klibs.rules.konsist.check.model.util.baseName

internal class UtilFileName : ArchitectureCheck {
    override val unitKinds: Set<UnitKind> = UnitKind.entries.toSet()

    override fun check(sources: UnitSources): List<Violation> {
        return sources.mainFiles.mapNotNull { file ->
            if (file.baseName !in VAGUE_NAMES) return@mapNotNull null
            sources.createViolation(
                RULE,
                file,
                file.baseName,
                "Rename ${file.baseName}.kt after what its functions do, or <Subject>Ext.kt for extensions."
            )
        }
    }

    private companion object {
        const val RULE = "UtilFileName"

        @JvmField
        val VAGUE_NAMES = setOf(
            "Utils",
            "Util",
            "Helpers",
            "Helper",
            "Extensions",
            "Ext",
            "Misc",
            "Common"
        )
    }
}
