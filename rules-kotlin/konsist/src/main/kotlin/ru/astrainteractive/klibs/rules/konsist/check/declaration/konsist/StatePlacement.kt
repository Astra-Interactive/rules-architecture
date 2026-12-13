package ru.astrainteractive.klibs.rules.konsist.check.declaration.konsist

import com.lemonappdev.konsist.api.KoModifier
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.konsist.ArchitectureCheck
import ru.astrainteractive.klibs.rules.konsist.check.konsist.UnitSources
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import ru.astrainteractive.klibs.rules.konsist.check.model.util.topLevelClasses
import ru.astrainteractive.klibs.rules.konsist.layout.model.Kind

/**
 * Reports a top-level `…State` data class, the state of a screen or a menu, that sits in a kind other than `model`:
 * the view or the menu reads it, so it is its own file in the `model` of its level (`arch-package.kt.md`, What goes in
 * one file). `NestedDataClass` exempts such a class from nesting; this check says where it goes instead. A sealed
 * state, a nested one and a class in a technology package or a test double are not judged, nor a file with no kind.
 */
internal class StatePlacement : ArchitectureCheck {
    override val unitKinds: Set<UnitKind> = UnitKind.entries.toSet()

    override fun check(sources: UnitSources): List<Violation> {
        return sources.mainFiles.flatMap { file ->
            val kind = sources.placementOf(file)?.kind
            if (kind == null || kind == Kind.MODEL || kind in EXEMPT_KINDS) return@flatMap emptyList()
            file.topLevelClasses()
                .filter { declaration -> declaration.hasModifier(KoModifier.DATA) }
                .filter { declaration -> declaration.name.length > STATE_SUFFIX.length }
                .filter { declaration -> declaration.name.endsWith(STATE_SUFFIX) }
                .map { declaration ->
                    val message = "Move ${declaration.name} to the model kind of its level, its own file: the " +
                        "view or the menu reads the state of a screen, so it is returned to another class " +
                        "(arch-package.kt.md, What goes in one file)."
                    sources.createViolation(
                        RULE,
                        file,
                        declaration,
                        declaration.name,
                        message
                    )
                }
        }
    }

    private companion object {
        const val RULE = "StatePlacement"
        const val STATE_SUFFIX = "State"

        @JvmField
        val EXEMPT_KINDS = setOf(
            Kind.IMPLEMENTATION,
            Kind.FAKE
        )
    }
}
