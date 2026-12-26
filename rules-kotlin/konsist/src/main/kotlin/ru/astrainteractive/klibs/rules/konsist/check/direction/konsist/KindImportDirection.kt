package ru.astrainteractive.klibs.rules.konsist.check.direction.konsist

import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
import ru.astrainteractive.klibs.rules.core.technology.util.isTechnologyName
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.konsist.ArchitectureCheck
import ru.astrainteractive.klibs.rules.konsist.check.konsist.UnitSources
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import ru.astrainteractive.klibs.rules.konsist.check.model.util.frameworkRegistrationTypes
import ru.astrainteractive.klibs.rules.konsist.check.model.util.isFactoryParameterOnly
import ru.astrainteractive.klibs.rules.konsist.check.model.util.isRequiredOverrideReference
import ru.astrainteractive.klibs.rules.konsist.check.model.util.packageName
import ru.astrainteractive.klibs.rules.konsist.check.model.util.sourceReferences
import ru.astrainteractive.klibs.rules.konsist.layout.model.Kind
import ru.astrainteractive.klibs.rules.konsist.layout.model.Placement
import ru.astrainteractive.klibs.rules.konsist.layout.util.describe

/**
 * Checks the direction table of `unit-dependencies.md`, Inside a unit, through imports and fully qualified
 * references between kinds.
 * Interfaces in `component`, `viewmodel`, `feature` and `usecase` are contract targets; concrete classes retain
 * their kind, and a use case still cannot call another use case through its interface.
 * A screen is used only by what hosts or opens it: another screen, a component's `Render()`, a router, and `di`.
 * A contract imports another contract only as a parameter of its nested `fun interface Factory`, which returns the
 * enclosing contract. An implementation imports another implementation only from its own technology package, or, in
 * a unit that is wholly one technology or platform, from any implementation of the unit.
 *
 * Imports outside the unit are checked only for framework registration interfaces, which stay outside the domain.
 */
internal class KindImportDirection : ArchitectureCheck {
    override val unitKinds: Set<UnitKind> = UnitKind.entries.toSet()

    private fun allowedTargets(from: Kind): Set<Kind> {
        return when (from) {
            Kind.MODEL -> setOf(Kind.MODEL)
            Kind.CONTRACT -> setOf(Kind.MODEL)
            Kind.USECASE -> setOf(
                Kind.MODEL,
                Kind.CONTRACT,
                Kind.UTIL,
                Kind.ROLE
            )
            Kind.FAKE -> setOf(
                Kind.CONTRACT,
                Kind.MODEL,
                Kind.UTIL,
                Kind.FAKE
            )
            Kind.UTIL -> setOf(
                Kind.MODEL,
                Kind.UTIL,
                Kind.THEME
            )
            Kind.IMPLEMENTATION -> setOf(
                Kind.MODEL,
                Kind.CONTRACT,
                Kind.UTIL,
                Kind.ROLE
            )
            Kind.ENTRY_POINT -> setOf(
                Kind.MODEL,
                Kind.CONTRACT,
                Kind.UTIL,
                Kind.USECASE,
                Kind.THEME,
                Kind.ROLE
            )
            Kind.THEME -> setOf(Kind.MODEL, Kind.THEME)
            Kind.ROLE -> setOf(
                Kind.MODEL,
                Kind.CONTRACT,
                Kind.UTIL,
                Kind.ROLE
            )
            Kind.DI -> Kind.entries.toSet()
        }
    }

    private class DirectionPolicy(private val sources: UnitSources) {
        fun isScreen(placement: Placement): Boolean {
            return placement.kindWord == Kind.COMPOSABLE_WORD && placement.subKind == SCREEN_SUB_KIND
        }

        private fun isRouterImplementation(from: Placement, fromKind: Kind): Boolean {
            return fromKind == Kind.IMPLEMENTATION && ROUTER_CONCEPT in from.concepts
        }

        private fun isUiKind(placement: Placement): Boolean {
            return placement.kind == Kind.ENTRY_POINT && placement.kindWord !in PLATFORM_INVOKED_WORDS
        }

        fun isScreenHost(from: Placement, fromKind: Kind): Boolean {
            if (fromKind == Kind.DI || isScreen(from) || isRouterImplementation(from, fromKind)) return true
            return from.subKind == null && from.kindWord == COMPONENT_WORD
        }

        fun isAllowedUiImport(from: Placement, fromKind: Kind, to: Placement): Boolean {
            if (!isUiKind(to)) return false
            return isUiKind(from) || isRouterImplementation(from, fromKind)
        }

        fun isTechnologyStorage(to: Placement): Boolean {
            if (sources.kind != UnitKind.TECHNOLOGY) return false
            val segments = to.concepts + listOfNotNull(to.kindWord) + to.below
            return segments.any { segment -> segment in TECHNOLOGY_STORAGE_WORDS }
        }

        private fun technologyPackage(placement: Placement): List<String>? {
            val segments = placement.concepts + listOfNotNull(placement.kindWord) + placement.below
            val index = segments.indexOfLast { segment ->
                isTechnologyName(segment) || segment in sources.layout.vocabulary.technologyWords
            }
            return if (index < 0) null else segments.take(index + 1)
        }

        fun isOwnTechnologyImplementation(from: Placement, to: Placement): Boolean {
            val isPlatformUnit = sources.context.platform &&
                (sources.kind == UnitKind.IMPL || sources.kind == UnitKind.CORE)
            if (from == to || sources.kind == UnitKind.TECHNOLOGY || isPlatformUnit) return true
            val technology = technologyPackage(from) ?: return false
            return technology == technologyPackage(to)
        }
    }

    private fun findScreenMessage(
        policy: DirectionPolicy,
        from: Placement,
        fromKind: Kind,
        to: Placement,
        importedName: String
    ): String? {
        if (!policy.isScreen(to) || policy.isScreenHost(from, fromKind)) return null
        return "${from.describe()} must not import $importedName from ${to.describe()}: a screen is used only by " +
            "what hosts or opens it, another screen, a component's Render(), a router or di."
    }

    private fun findKindMessage(
        sources: UnitSources,
        policy: DirectionPolicy,
        from: Placement,
        fromKind: Kind,
        to: Placement,
        importedName: String
    ): String? {
        val toKind = to.kind ?: return null
        if (toKind in allowedTargets(fromKind)) return null
        val isImplementation = fromKind == Kind.IMPLEMENTATION && toKind == Kind.IMPLEMENTATION
        if (isImplementation && policy.isOwnTechnologyImplementation(from, to)) return null
        if (fromKind == Kind.UTIL && policy.isTechnologyStorage(to)) return null
        val isContractData = sources.contractDataTypes.any { name ->
            importedName == name || importedName.startsWith("$name.")
        }
        if (fromKind == Kind.UTIL && isContractData) return null
        if (policy.isAllowedUiImport(from, fromKind, to)) return null
        val kindName = fromKind.name.lowercase().replace('_', ' ')
        val article = if (kindName.first() in VOWELS) "an" else "a"
        val allowed = allowedTargets(fromKind).joinToString { kind -> kind.name.lowercase().replace('_', ' ') }
        val ownTechnology = if (isImplementation) {
            ", and on the implementations of its own technology package or unit"
        } else {
            ""
        }
        return "${from.describe()} must not import $importedName from ${to.describe()}: " +
            "$article $kindName kind depends on $allowed only$ownTechnology."
    }

    private fun resolveTarget(
        sources: UnitSources,
        fromKind: Kind,
        importedName: String,
        projectInterfaces: Set<String>
    ): Placement? {
        val targetPackage = sources.packageOfImport(importedName) ?: return null
        val placement = sources.layout.placementOf(targetPackage) ?: return null
        val isContractHome = placement.kindWord in STATE_HOLDER_WORDS || placement.kind == Kind.USECASE
        val isUsecaseCall = fromKind == Kind.USECASE && placement.kind == Kind.USECASE
        return if (isContractHome && !isUsecaseCall && importedName in projectInterfaces) {
            placement.copy(kind = Kind.CONTRACT)
        } else {
            placement
        }
    }

    private fun checkFile(
        sources: UnitSources,
        file: KoFileDeclaration,
        projectInterfaces: Set<String>,
        references: Set<String>
    ): List<Violation> {
        val from = sources.placementOf(file) ?: return emptyList()
        val fromKind = from.kind ?: return emptyList()
        val policy = DirectionPolicy(sources)
        return references.mapNotNull { importedName ->
            if (fromKind == Kind.FAKE && file.isRequiredOverrideReference(importedName, projectInterfaces)) {
                return@mapNotNull null
            }
            val to = resolveTarget(
                sources,
                fromKind,
                importedName,
                projectInterfaces
            ) ?: return@mapNotNull null
            val isFactoryParameter = fromKind == Kind.CONTRACT &&
                to.kind == Kind.CONTRACT &&
                file.isFactoryParameterOnly(importedName)
            if (isFactoryParameter) return@mapNotNull null
            val message = findScreenMessage(
                policy,
                from,
                fromKind,
                to,
                importedName
            ) ?: findKindMessage(
                sources,
                policy,
                from,
                fromKind,
                to,
                importedName
            ) ?: return@mapNotNull null
            sources.createViolation(
                RULE,
                file,
                importedName,
                message
            )
        }
    }

    override fun check(sources: UnitSources): List<Violation> {
        val registrationInterfaces = (sources.mainFiles + sources.dependencyFiles)
            .filter { file ->
                val word = file.packageName.substringAfterLast('.')
                Kind.fromSegment(word, sources.layout.vocabulary) == Kind.ENTRY_POINT
            }
            .flatMap { file -> file.interfaces(includeNested = false) }
            .filter { declaration -> declaration.frameworkRegistrationTypes().isNotEmpty() }
            .mapNotNull { declaration -> declaration.fullyQualifiedName }
            .toSet()
        val projectInterfaces = sources.mainFiles.flatMap { file ->
            file.interfaces(includeNested = true).mapNotNull { declaration -> declaration.fullyQualifiedName }
        }.toSet()
        val testFakes = sources.testFiles.filter { file -> sources.placementOf(file)?.kind == Kind.FAKE }
        return sources.mainFiles.plus(testFakes).flatMap { file ->
            val kind = sources.placementOf(file)?.kind
            val references = file.sourceReferences()
            val registrations = references.intersect(registrationInterfaces)
            val violations = if (kind in DOMAIN_KINDS) {
                registrations.map { reference ->
                    sources.createViolation(
                        RULE,
                        file,
                        reference,
                        "A domain model, contract or use case must not depend on framework registration $reference."
                    )
                }
            } else {
                emptyList()
            }
            val registrationHandled = kind in DOMAIN_KINDS || kind in REGISTRATION_CONSUMERS
            val checkedReferences = if (registrationHandled) references - registrations else references
            violations + checkFile(
                sources,
                file,
                projectInterfaces,
                checkedReferences
            )
        }
    }

    private companion object {
        @JvmField
        val DOMAIN_KINDS = setOf(
            Kind.MODEL,
            Kind.CONTRACT,
            Kind.USECASE
        )

        @JvmField
        val REGISTRATION_CONSUMERS = setOf(
            Kind.ENTRY_POINT,
            Kind.IMPLEMENTATION,
            Kind.DI
        )

        const val RULE = "KindImportDirection"
        const val SCREEN_SUB_KIND = "screen"

        const val COMPONENT_WORD = "component"
        const val VOWELS = "aeiou"
        const val ROUTER_CONCEPT = "router"

        @JvmField
        val STATE_HOLDER_WORDS = setOf(
            "component",
            "feature",
            "viewmodel"
        )

        @JvmField
        val PLATFORM_INVOKED_WORDS = setOf(
            "command",
            "error",
            "event",
            "expansion",
            "job",
            "migration",
            "route",
            "service",
            "warmup"
        )

        @JvmField
        val TECHNOLOGY_STORAGE_WORDS = setOf(
            "table",
            "entity",
            "database"
        )
    }
}
