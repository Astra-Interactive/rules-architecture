package ru.astrainteractive.klibs.rules.konsist.check.placement.konsist

import com.lemonappdev.konsist.api.declaration.KoBaseDeclaration
import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
import com.lemonappdev.konsist.api.declaration.KoInterfaceDeclaration
import com.lemonappdev.konsist.api.provider.KoNameProvider
import com.lemonappdev.konsist.api.provider.KoParentProvider
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.konsist.ArchitectureCheck
import ru.astrainteractive.klibs.rules.konsist.check.konsist.UnitSources
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import ru.astrainteractive.klibs.rules.konsist.check.model.util.packageName
import ru.astrainteractive.klibs.rules.konsist.check.model.util.topLevelClasses
import ru.astrainteractive.klibs.rules.konsist.layout.model.Kind

/**
 * Reports a class or object in a `stub` kind that implements no contract: a stub is a stub or preview implementation
 * of an interface from an `api` kind or an `api` unit (`arch-package.md`, Concepts and kinds 3). A contract is an
 * interface in an `api` kind or in the `usecase`, `component`, `viewmodel` or `feature` kind of the unit or of a unit
 * it depends on (the kind of a dependency's package is its last kind word). A parent is resolved through the file's
 * imports and package, not through a type solver, so a parent that is not declared in those sources does not count.
 */
internal class StubShape : ArchitectureCheck {
    override val unitKinds: Set<UnitKind> = UnitKind.entries.toSet()

    private fun findContractInterfaces(
        files: List<KoFileDeclaration>,
        kindWordOf: (KoFileDeclaration) -> String?
    ): List<String> {
        return files
            .filter { file -> kindWordOf(file) in CONTRACT_KIND_WORDS }
            .flatMap { file -> file.interfaces(includeNested = false) }
            .mapNotNull(KoInterfaceDeclaration::fullyQualifiedName)
    }

    private fun findContracts(sources: UnitSources): Set<String> {
        val own = findContractInterfaces(sources.mainFiles) { file -> sources.placementOf(file)?.kindWord }
        val dependencies = findContractInterfaces(sources.dependencyFiles) { file ->
            file.packageName.split('.').lastOrNull { segment ->
                Kind.fromSegment(segment, sources.layout.vocabulary) != null
            }
        }
        return (own + dependencies).toSet()
    }

    private fun resolveCandidates(file: KoFileDeclaration, parentName: String): List<String> {
        val reference = parentName.substringBefore('<').trim()
        if ('.' in reference) return listOf(reference)
        val explicit = file.imports
            .filter { declaration ->
                val visibleName = declaration.alias?.name ?: declaration.name.substringAfterLast('.')
                !declaration.isWildcard && visibleName == reference
            }
            .map { declaration -> declaration.name }
        if (explicit.isNotEmpty()) return explicit
        val wildcard = file.imports
            .filter { declaration -> declaration.isWildcard }
            .map { declaration -> "${declaration.name}.$reference" }
        return wildcard + "${file.packageName}.$reference"
    }

    private fun <T> findViolations(
        sources: UnitSources,
        file: KoFileDeclaration,
        declarations: List<T>,
        contracts: Set<String>
    ): List<Violation> where T : KoBaseDeclaration, T : KoNameProvider, T : KoParentProvider {
        return declarations
            .filterNot { declaration ->
                declaration.parents().any { parent ->
                    resolveCandidates(file, parent.name).any { candidate -> candidate in contracts }
                }
            }
            .map { declaration ->
                val message = "Make ${declaration.name} implement a contract: a class in stub is a stub or " +
                    "preview implementation of an interface from an api kind or an api unit " +
                    "(arch-package.md, Concepts and kinds 3)."
                sources.createViolation(
                    RULE,
                    file,
                    declaration,
                    declaration.name,
                    message
                )
            }
    }

    override fun check(sources: UnitSources): List<Violation> {
        val contracts = findContracts(sources)
        return sources.mainFiles
            .filter { file -> sources.placementOf(file)?.kindWord == STUB_WORD }
            .flatMap { file ->
                findViolations(
                    sources,
                    file,
                    file.topLevelClasses(),
                    contracts
                ) + findViolations(
                    sources,
                    file,
                    file.objects(includeNested = false),
                    contracts
                )
            }
    }

    private companion object {
        const val RULE = "StubShape"
        const val STUB_WORD = "stub"

        @JvmField
        val CONTRACT_KIND_WORDS = setOf(
            "api",
            "usecase",
            "component",
            "viewmodel",
            "feature"
        )
    }
}
