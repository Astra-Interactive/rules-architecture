package ru.astrainteractive.klibs.rules.structure.graph.structure

import ru.astrainteractive.klibs.rules.structure.unit.api.StructureCheck
import ru.astrainteractive.klibs.rules.structure.unit.model.BuildUnit
import ru.astrainteractive.klibs.rules.structure.unit.model.StructureViolation

/**
 * Checks the unit table of `unit-dependencies.md`, Between units, from one unit's own dependencies: `core` depends on
 * no feature unit, and nothing but the entry point depends on an `impl` unit or on a feature's platform unit
 * (`gui/bukkit`). `core`'s own platform unit (`core/bukkit`) is part of `core`. A test-only dependency follows the
 * unit's row plus shared fakes.
 */
public class UnitDependency : StructureCheck {
    override fun check(unit: BuildUnit): List<StructureViolation> {
        val production = UnitDependencyDirection.findForbidden(unit).map { dependency ->
            StructureViolation(
                RULE,
                BUILD_FILE,
                dependency,
                UnitDependencyDirection.message(unit, dependency)
            )
        }
        val test = UnitDependencyDirection.findForbiddenInTests(unit).map { dependency ->
            StructureViolation(
                RULE,
                BUILD_FILE,
                dependency,
                UnitDependencyDirection.testMessage(unit, dependency)
            )
        }
        return production + test
    }

    private companion object {
        const val RULE = "UnitDependency"
        const val BUILD_FILE = "build.gradle.kts"
    }
}
