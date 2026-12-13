package ru.astrainteractive.klibs.rules.structure.graph.structure

import ru.astrainteractive.klibs.rules.structure.unit.model.BuildUnit
import ru.astrainteractive.klibs.rules.structure.unit.model.StructureViolation

/**
 * Reports a published library unit that has an `api` or `impl` unit beside it under the same parent: a published
 * library is a project of its own whose units have no `api`/`impl` split, a capability being a package in the unit
 * of its platform scope (`arch-package.md`, Units 1). Both units of a published split are reported, and a published
 * unit beside one; an unpublished split, such as a plugin's, is not judged.
 */
public class PublishedLibrarySplit {
    private fun isPublished(unit: BuildUnit): Boolean = unit.context?.publishedLibrary ?: unit.isLibrary

    private fun parentOf(unit: BuildUnit): String = unit.path.substringBeforeLast(':')

    public fun check(units: List<BuildUnit>): List<StructureViolation> {
        return units
            .filterNot(BuildUnit::isRoot)
            .filter(::isPublished)
            .filter { unit ->
                units.any { sibling ->
                    sibling.path != unit.path &&
                        parentOf(sibling) == parentOf(unit) &&
                        sibling.name in SPLIT_NAMES
                }
            }
            .map { unit ->
                StructureViolation(
                    RULE,
                    ".",
                    unit.path,
                    "Remove the api/impl split of ${unit.path}: a published library has no api/impl split; a " +
                        "capability is a package in the unit of its platform scope, and a unit only when it " +
                        "brings dependencies the others must not inherit (arch-package.md, Units 1)."
                )
            }
    }

    private companion object {
        const val RULE = "PublishedLibrarySplit"

        @JvmField
        val SPLIT_NAMES = setOf(
            "api",
            "impl"
        )
    }
}
