package ru.astrainteractive.klibs.rules.konsist.check.declaration.konsist

import com.lemonappdev.konsist.api.declaration.KoClassDeclaration
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.konsist.ArchitectureCheck
import ru.astrainteractive.klibs.rules.konsist.check.konsist.UnitSources
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import ru.astrainteractive.klibs.rules.konsist.check.model.util.topLevelClasses
import ru.astrainteractive.klibs.rules.konsist.layout.model.Kind

/**
 * Reports an interface in an `api` kind that is named like a class of the `model` kind of the same concept: an
 * entity gets no interface, the class is the type (`domain-shape.md`, Entity interface). A
 * read-only data interface in `model` (`interface Page<T>`) is not a contract and is not reported.
 */
internal class EntityContract : ArchitectureCheck {
    override val unitKinds: Set<UnitKind> = UnitKind.entries.toSet()

    override fun check(sources: UnitSources): List<Violation> {
        val modelClassNames = sources.mainFiles
            .filter { file -> sources.placementOf(file)?.kind == Kind.MODEL }
            .groupBy { file -> sources.placementOf(file)?.concepts.orEmpty() }
            .mapValues { entry ->
                entry.value
                    .flatMap { file -> file.topLevelClasses() }
                    .map(KoClassDeclaration::name)
                    .toSet()
            }
        return sources.mainFiles
            .filter { file -> sources.placementOf(file)?.kind == Kind.CONTRACT }
            .flatMap { file ->
                val modelNames = modelClassNames[sources.placementOf(file)?.concepts.orEmpty()].orEmpty()
                file.interfaces(includeNested = false)
                    .filter { declaration -> declaration.name in modelNames }
                    .map { declaration ->
                        val message = "Remove the interface ${declaration.name}: an entity gets no interface, " +
                            "the model class ${declaration.name} of the same concept is the type " +
                            "(domain-shape.md, Entity interface)."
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
        const val RULE = "EntityContract"
    }
}
