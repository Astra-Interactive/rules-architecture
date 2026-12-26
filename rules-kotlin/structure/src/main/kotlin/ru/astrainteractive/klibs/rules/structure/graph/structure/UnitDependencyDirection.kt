package ru.astrainteractive.klibs.rules.structure.graph.structure

import ru.astrainteractive.klibs.rules.core.unit.model.UnitContext
import ru.astrainteractive.klibs.rules.structure.unit.model.BuildUnit
import ru.astrainteractive.klibs.rules.structure.unit.structure.isPlatformUnitName
import ru.astrainteractive.klibs.rules.structure.unit.structure.isTechnologyUnitName
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind as Kind

internal object UnitDependencyDirection {
    private const val CORE_NAME = "core"
    private const val DESIGN_SYSTEM_NAME = "ui"

    private val API_UNIT_NAMES = setOf(
        "api",
        "contract",
        "dao"
    )

    private class UnitIdentity(
        val kind: Kind,
        val platform: Boolean,
        val host: Boolean,
        val uiCore: Boolean
    ) {
        private fun isPlatformFreeCore(): Boolean = kind == Kind.CORE && !platform && !uiCore

        private fun allowsCore(target: UnitIdentity): Boolean {
            return when {
                platform -> !target.uiCore
                uiCore -> !target.platform
                else -> !target.platform && !target.uiCore
            }
        }

        private fun allowsImpl(target: UnitIdentity): Boolean {
            return target.kind == Kind.API ||
                (target.kind == Kind.CORE && !target.uiCore && (platform || !target.platform))
        }

        private fun allowsUi(target: UnitIdentity, sameParent: Boolean): Boolean {
            return target.kind == Kind.API ||
                target.kind == Kind.CORE ||
                (target.kind == Kind.IMPL && sameParent) ||
                (host && target.kind == Kind.UI)
        }

        fun allows(target: UnitIdentity, sameParent: Boolean): Boolean {
            return when (kind) {
                Kind.ENTRY_POINT -> target.kind != Kind.FAKE && target.kind != Kind.ENTRY_POINT
                Kind.API, Kind.TECHNOLOGY -> target.kind == Kind.API || target.isPlatformFreeCore()
                Kind.IMPL -> allowsImpl(target)
                Kind.UI -> allowsUi(target, sameParent)
                Kind.CORE -> target.kind == Kind.CORE && allowsCore(target)
                Kind.FAKE -> target.kind == Kind.API && sameParent
            }
        }

        fun implDependencyMessage(dependency: String): String {
            return if (kind == Kind.API) {
                "An api unit never depends on an impl unit: depend on the api unit next to $dependency."
            } else {
                "Only the entry point depends on $dependency: depend on the api unit next to it."
            }
        }

        companion object {
            fun isUiCorePath(segments: List<String>): Boolean {
                return DESIGN_SYSTEM_NAME in segments.dropWhile { segment -> segment != CORE_NAME } ||
                    segments.last() == DESIGN_SYSTEM_NAME
            }
        }
    }

    private fun detectIdentity(path: String, isEntryPoint: Boolean): UnitIdentity {
        val segments = path.split(':')
        val name = segments.last()
        if (isEntryPoint || "instances" in segments) {
            return UnitIdentity(
                Kind.ENTRY_POINT,
                platform = false,
                host = false,
                uiCore = false
            )
        }
        if (CORE_NAME in segments) {
            val platform = isPlatformUnitName(name)
            return UnitIdentity(
                Kind.CORE,
                platform = platform,
                host = false,
                uiCore = !platform && UnitIdentity.isUiCorePath(segments)
            )
        }
        return when {
            name in API_UNIT_NAMES -> UnitIdentity(
                Kind.API,
                platform = false,
                host = false,
                uiCore = false
            )
            name == "fake" -> UnitIdentity(
                Kind.FAKE,
                platform = false,
                host = false,
                uiCore = false
            )
            isTechnologyUnitName(name) -> UnitIdentity(
                Kind.TECHNOLOGY,
                platform = false,
                host = false,
                uiCore = false
            )
            isPlatformUnitName(name) -> UnitIdentity(
                Kind.IMPL,
                platform = true,
                host = false,
                uiCore = false
            )
            else -> UnitIdentity(
                Kind.IMPL,
                platform = false,
                host = false,
                uiCore = false
            )
        }
    }

    private fun resolveIdentity(
        path: String,
        context: UnitContext?,
        isEntryPoint: Boolean = false
    ): UnitIdentity {
        if (context == null) return detectIdentity(path, isEntryPoint)
        val hasCompose = context.compilations.any { compilation ->
            !compilation.test && compilation.compose == true
        }
        val isUiPath = UnitIdentity.isUiCorePath(path.split(':'))
        val uiCore = context.kind == Kind.CORE && !context.platform && (hasCompose || isUiPath)
        return UnitIdentity(
            kind = context.kind,
            platform = context.platform,
            host = context.host,
            uiCore = uiCore
        )
    }

    fun kindOf(unit: BuildUnit): Kind = resolveIdentity(unit.path, unit.context, unit.isEntryPoint).kind

    fun targetKind(unit: BuildUnit, dependency: String): Kind {
        return resolveIdentity(dependency, unit.dependencyContexts[dependency]).kind
    }

    fun validateExceptions(unit: BuildUnit) {
        unit.context?.allowedDependencies.orEmpty().keys.forEach { dependency ->
            require(kindOf(unit) != Kind.FAKE) {
                "Fake unit ${unit.path} cannot declare dependency exceptions: it depends only on its own api unit"
            }
            require(dependency in unit.projectDependencies) {
                "Dependency exception for $dependency in ${unit.path} has no declared production edge"
            }
            val target = targetKind(unit, dependency)
            require(target != Kind.FAKE && target != Kind.ENTRY_POINT) {
                "Dependency exception for $dependency in ${unit.path} cannot target role $target"
            }
        }
    }

    fun findForbidden(unit: BuildUnit): List<String> {
        validateExceptions(unit)
        return findForbiddenAmong(
            unit,
            unit.projectDependencies,
            isTestSourceSet = false
        )
    }

    fun findForbiddenInTests(unit: BuildUnit): List<String> {
        return findForbiddenAmong(
            unit,
            unit.testProjectDependencies - unit.projectDependencies,
            isTestSourceSet = true
        )
    }

    private fun findForbiddenAmong(
        unit: BuildUnit,
        dependencies: Set<String>,
        isTestSourceSet: Boolean
    ): List<String> {
        val source = resolveIdentity(unit.path, unit.context, unit.isEntryPoint)
        val published = unit.context?.publishedLibrary ?: unit.isLibrary
        val allowedDependencies = unit.context?.allowedDependencies.orEmpty()
        return dependencies
            .filter { dependency ->
                val target = resolveIdentity(dependency, unit.dependencyContexts[dependency])
                val sameParent = unit.path.substringBeforeLast(':') == dependency.substringBeforeLast(':')
                when {
                    isTestSourceSet && target.kind == Kind.FAKE -> false
                    source.kind == Kind.FAKE -> !source.allows(target, sameParent)
                    published && source.kind != Kind.CORE ->
                        target.kind == Kind.FAKE || target.kind == Kind.ENTRY_POINT
                    else -> !source.allows(target, sameParent) && dependency !in allowedDependencies
                }
            }
            .sorted()
    }

    fun testMessage(unit: BuildUnit, dependency: String): String {
        if (targetKind(unit, dependency) == Kind.ENTRY_POINT) {
            return "Drop $dependency: nothing depends on an entry-point unit."
        }
        return "The test dependency $dependency is not allowed for ${unit.path}: a test source set takes its unit's " +
            "dependency row plus shared fakes from a fake unit or testFixtures, so depend on an api unit, " +
            "platform-free core or a fake unit instead."
    }

    fun message(unit: BuildUnit, dependency: String): String {
        val source = resolveIdentity(unit.path, unit.context, unit.isEntryPoint)
        val target = resolveIdentity(dependency, unit.dependencyContexts[dependency])
        return when {
            target.kind == Kind.FAKE ->
                "Drop the production dependency on $dependency: shared fakes are consumed only by tests."
            target.kind == Kind.ENTRY_POINT -> "Drop $dependency: nothing depends on an entry-point unit."
            source.kind == Kind.CORE && target.kind != Kind.CORE ->
                "core depends on no feature unit: drop $dependency."
            source.kind == Kind.TECHNOLOGY ->
                "Drop $dependency: a technology unit may depend only on api units and platform-free core."
            source.kind == Kind.UI && target.kind == Kind.IMPL ->
                "${unit.path} may depend on an impl unit only when both Gradle paths have the same immediate " +
                    "parent: drop $dependency or declare an exact exception."
            source.kind == Kind.UI && target.kind == Kind.UI ->
                "${unit.path} may depend on another UI unit only when host = true: drop $dependency."
            target.kind == Kind.IMPL && target.platform ->
                "Only the entry point depends on the platform unit $dependency: depend on the api unit next to it."
            target.kind == Kind.IMPL -> source.implDependencyMessage(dependency)
            else ->
                "The dependency $dependency is not allowed for ${unit.path} by the unit direction table: depend " +
                    "on an api unit or platform-free core instead."
        }
    }
}
