package ru.astrainteractive.klibs.rules.konsist.check.placement.konsist

import com.lemonappdev.konsist.api.declaration.KoBaseDeclaration
import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
import com.lemonappdev.konsist.api.provider.KoNameProvider
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.konsist.ArchitectureCheck
import ru.astrainteractive.klibs.rules.konsist.check.konsist.UnitSources
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import ru.astrainteractive.klibs.rules.konsist.check.model.util.baseName
import ru.astrainteractive.klibs.rules.konsist.check.model.util.topLevelClasses
import ru.astrainteractive.klibs.rules.konsist.check.model.util.topLevelNames
import ru.astrainteractive.klibs.rules.konsist.layout.model.Kind
import ru.astrainteractive.klibs.rules.konsist.layout.model.Placement
import ru.astrainteractive.klibs.rules.konsist.layout.util.describe

internal class KindShape : ArchitectureCheck {
    override val unitKinds: Set<UnitKind> = UnitKind.entries.toSet()

    private fun packagePath(placement: Placement): String {
        val segments = placement.concepts + listOfNotNull(placement.kindWord, placement.subKind) + placement.below
        return segments.joinToString("/")
    }

    private fun findComposableMessage(file: KoFileDeclaration, placement: Placement, subKind: String): String? {
        val path = packagePath(placement)
        if (subKind in LEVEL_KINDS) {
            return "Move ${file.baseName} out of '$path': $subKind is a kind of the level, never a sub-package of " +
                "composable."
        }
        if (placement.below.isEmpty()) return null
        return "Move ${file.baseName} out of '$path': a composable sub-package holds only files."
    }

    private fun declaresOnlyInterfacesNamed(file: KoFileDeclaration, suffix: String): Boolean {
        val interfaceNames = file.interfaces(includeNested = false).map(KoNameProvider::name)
        val allEndWithSuffix = interfaceNames.all { name -> name.endsWith(suffix) }
        return interfaceNames.isNotEmpty() && allEndWithSuffix && file.topLevelNames().size == interfaceNames.size
    }

    private fun findApiMessage(sources: UnitSources, file: KoFileDeclaration, placement: Placement): String? {
        if (sources.kind != UnitKind.API) return null
        val kindWord = placement.kindWord ?: return null
        val path = packagePath(placement)
        val stateHolderSuffix = STATE_HOLDER_SUFFIXES[kindWord]
        if (stateHolderSuffix != null) {
            if (declaresOnlyInterfacesNamed(file, stateHolderSuffix)) return null
            return "Move ${file.baseName} out of '$path': an api unit holds only interfaces named " +
                "...$stateHolderSuffix in $kindWord; move the implementation to the feature's impl unit."
        }
        if (placement.kind == Kind.ROLE || kindWord in API_KIND_WORDS) return null
        return "Move ${file.baseName} out of '$path': an api unit holds only the " +
            "${API_KIND_WORDS.joinToString(", ")} and role kinds, not $kindWord."
    }

    private fun findMessage(sources: UnitSources, file: KoFileDeclaration, placement: Placement): String? {
        val kind = placement.kind
        if (kind == null && placement.concepts.isEmpty()) {
            if (sources.kind == UnitKind.ENTRY_POINT) return null
            return "Move ${file.baseName} into a kind package: the unit root holds only packages."
        }
        if (placement.concepts.size > MAX_CONCEPT_DEPTH) {
            return "Move ${file.baseName} out of '${packagePath(placement)}': a concept holds at most one " +
                "sub-concept, a path reads <unit root>/<concept>/<sub-concept>/<kind> " +
                "(arch-package.md, Concepts and kinds)."
        }
        if (kind == null) {
            return "Move ${file.baseName} into a kind package of ${placement.describe()}: a concept package " +
                "holds only packages."
        }
        val apiMessage = findApiMessage(
            sources,
            file,
            placement
        )
        if (apiMessage != null) return apiMessage
        val subKind = placement.subKind
        if (subKind != null) {
            return findComposableMessage(
                file,
                placement,
                subKind
            )
        }
        if (placement.below.isEmpty() || kind == Kind.IMPLEMENTATION) return null
        return "Move ${file.baseName} out of '${packagePath(placement)}': a kind package holds only files."
    }

    private fun findMixedComposables(sources: UnitSources): List<Violation> {
        val splitComposables = sources.mainFiles
            .mapNotNull(sources::placementOf)
            .filter { placement -> placement.subKind != null }
            .map { placement -> placement.concepts.plus(listOfNotNull(placement.kindWord)).joinToString("/") }
            .toSet()
        return sources.mainFiles.mapNotNull { file ->
            val placement = sources.placementOf(file) ?: return@mapNotNull null
            val isComposableFile = placement.kindWord == Kind.COMPOSABLE_WORD && placement.subKind == null
            val path = placement.concepts.plus(listOfNotNull(placement.kindWord)).joinToString("/")
            if (!isComposableFile || path !in splitComposables) return@mapNotNull null
            val message = "Move ${file.baseName} into a sub-package of ${placement.describe()}: composable holds " +
                "files or sub-packages, never both."
            sources.createViolation(
                RULE,
                file,
                file.baseName,
                message
            )
        }
    }

    private fun <T> createMisnamedRoleViolations(
        sources: UnitSources,
        file: KoFileDeclaration,
        suffix: String,
        declarations: List<T>
    ): List<Violation> where T : KoBaseDeclaration, T : KoNameProvider {
        return declarations
            .filterNot { declaration -> declaration.name.endsWith(suffix) }
            .map { declaration ->
                sources.createViolation(
                    RULE,
                    file,
                    declaration,
                    declaration.name,
                    "Rename ${declaration.name} so that its name ends with $suffix: a role kind holds the classes " +
                        "and objects its word names."
                )
            }
    }

    private fun <T> createNotRoleTypeViolations(
        sources: UnitSources,
        file: KoFileDeclaration,
        placement: Placement,
        declarations: List<T>
    ): List<Violation> where T : KoBaseDeclaration, T : KoNameProvider {
        return declarations.map { declaration ->
            sources.createViolation(
                RULE,
                file,
                declaration,
                declaration.name,
                "Move ${declaration.name} out of '${packagePath(placement)}': a role kind holds classes and " +
                    "objects only."
            )
        }
    }

    private fun checkRoleKindFile(
        sources: UnitSources,
        file: KoFileDeclaration,
        placement: Placement
    ): List<Violation> {
        val suffix = checkNotNull(placement.kindWord).replaceFirstChar(Char::uppercase)
        val misnamedClasses = createMisnamedRoleViolations(
            sources,
            file,
            suffix,
            file.topLevelClasses()
        )
        val misnamedObjects = createMisnamedRoleViolations(
            sources,
            file,
            suffix,
            file.objects(includeNested = false)
        )
        val functions = createNotRoleTypeViolations(
            sources,
            file,
            placement,
            file.functions(includeNested = false, includeLocal = false)
        )
        val interfaces = createNotRoleTypeViolations(
            sources,
            file,
            placement,
            file.interfaces(includeNested = false)
        )
        return misnamedClasses + misnamedObjects + functions + interfaces
    }

    private fun findRoleKindViolations(sources: UnitSources): List<Violation> {
        return sources.mainFiles.flatMap { file ->
            val placement = sources.placementOf(file)
            if (placement?.kind != Kind.ROLE) return@flatMap emptyList()
            checkRoleKindFile(
                sources,
                file,
                placement
            )
        }
    }

    override fun check(sources: UnitSources): List<Violation> {
        val shapeViolations = sources.mainFiles.mapNotNull { file ->
            val placement = sources.placementOf(file) ?: return@mapNotNull null
            val message = findMessage(
                sources,
                file,
                placement
            ) ?: return@mapNotNull null
            sources.createViolation(
                RULE,
                file,
                file.baseName,
                message
            )
        }
        return shapeViolations + findMixedComposables(sources) + findRoleKindViolations(sources)
    }

    private companion object {
        const val RULE = "KindShape"
        const val MAX_CONCEPT_DEPTH = 2

        @JvmField
        val STATE_HOLDER_SUFFIXES = mapOf(
            "component" to "Component",
            "feature" to "Feature",
            "viewmodel" to "ViewModel"
        )

        @JvmField
        val API_KIND_WORDS = listOf(
            "api",
            "model",
            "util",
            "usecase",
            "stub",
            "di",
            "memory",
            "decorator",
            "component",
            "viewmodel",
            "feature"
        )

        @JvmField
        val LEVEL_KINDS = setOf(
            "model",
            "util",
            "theme"
        )
    }
}
