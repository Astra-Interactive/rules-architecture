package ru.astrainteractive.klibs.rules.konsist.check.direction.konsist

import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.konsist.ArchitectureCheck
import ru.astrainteractive.klibs.rules.konsist.check.konsist.UnitSources
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import ru.astrainteractive.klibs.rules.konsist.check.model.util.FRAMEWORK_PREFIXES
import ru.astrainteractive.klibs.rules.konsist.check.model.util.frameworkRegistrationTypes
import ru.astrainteractive.klibs.rules.konsist.check.model.util.isFrameworkRegistration
import ru.astrainteractive.klibs.rules.konsist.check.model.util.sourceReferences
import ru.astrainteractive.klibs.rules.konsist.check.model.util.topLevelClasses
import ru.astrainteractive.klibs.rules.konsist.layout.model.Kind

/**
 * Reports a platform, framework or ORM import in `model`, `api` and `usecase`, and anywhere in an `api` unit,
 * which holds platform-free code only. An import is a platform import when it starts with a built-in framework prefix
 * (Decompose's `com.arkivanov` among them) or when a package segment of an import from outside the unit is one of
 * the project's configured `technologyWords`. The words derived from the unit's libraries name technology packages
 * only: an ordinary library is no platform because the unit depends on it.
 *
 * Mixed app core admits common Ktor client wiring in `di` and Android types in Android-only `util` source sets.
 * Platform and technology units keep their explicit model, contract and use-case boundaries; their implementation
 * packages may import their platform. In a Compose UI unit, `model` and the UI kinds may import Compose: an `api`
 * unit whose state holder declares `Render()` is such a unit. The UI kinds of an `api` unit may import Decompose,
 * whose `ComponentContext` and `Value` a component's interface uses.
 *
 * A state holder (`viewmodel`, `feature`) imports no Compose UI type in any unit, whatever the Compose allowance of
 * the UI kinds: `androidx.compose` and `org.jetbrains.compose` `ui`, `foundation`, `material`,
 * `material3`, `graphics`, `text` and `animation` are reported, `androidx.compose.runtime` is not
 * (`arch-package.md`, Contracts and implementations). A Decompose `component` is no state holder here: it owns
 * its `Render()`.
 *
 * A framework's exception subclass in `model` is allowed only in the entry-point and platform units, which import
 * the platform (`domain-shape.kt.md`, Platform imports); in any other unit the base type is reported.
 */
internal class PlatformImport : ArchitectureCheck {
    override val unitKinds: Set<UnitKind> = UnitKind.entries.toSet()

    private fun isUiCore(sources: UnitSources): Boolean {
        if (sources.kind != UnitKind.CORE || sources.context.platform) return false
        val hasCompose = sources.context.compilations.any { compilation ->
            !compilation.test && compilation.compose == true
        }
        val segments = sources.unitPath.orEmpty().split(':')
        val isUiPath = DESIGN_SYSTEM_NAME in segments.dropWhile { segment -> segment != CORE_NAME } ||
            segments.last() == DESIGN_SYSTEM_NAME
        return hasCompose || isUiPath
    }

    private fun isChecked(sources: UnitSources, file: KoFileDeclaration): Boolean {
        val isPlatformFreeCore = sources.kind == UnitKind.CORE && !sources.context.platform && !isUiCore(sources)
        if (sources.kind == UnitKind.API || isPlatformFreeCore) return true
        return sources.placementOf(file)?.kind in CHECKED_KINDS
    }

    private fun isPlatformReference(sources: UnitSources, reference: String): Boolean {
        if (FRAMEWORK_PREFIXES.any(reference::startsWith)) return true
        val technologyWords = sources.configuredTechnologyWords
        if (technologyWords.isEmpty() || sources.packageOfImport(reference) != null) return false
        val packageName = if (reference.endsWith(".*")) {
            reference.removeSuffix(".*")
        } else {
            reference.substringBeforeLast('.')
        }
        return packageName.split('.').any { segment -> segment in technologyWords }
    }

    private fun isAllowedCoreIntegration(sources: UnitSources, file: KoFileDeclaration, reference: String): Boolean {
        if (sources.kind != UnitKind.CORE || sources.context.platform) return false
        val sourceSet = sources.mainSourceSetOf(file) ?: return false
        val kind = sources.placementOf(file)?.kind
        val clientImport = reference.startsWith("io.ktor.client.")
        val engineImport = reference.startsWith("io.ktor.client.engine.")
        val client = clientImport && !engineImport
        val engineApi = reference.removePrefix("io.ktor.client.engine.")
        val commonEngineApi = engineImport && '.' !in engineApi
        val serialization = reference.startsWith("io.ktor.serialization.kotlinx.json.")
        val commonKtor = client || commonEngineApi || serialization
        if (kind == Kind.DI && commonKtor) return true
        val androidType = reference.startsWith("android.") || reference.startsWith("androidx.")
        if (kind != Kind.UTIL || !androidType) return false
        if (sourceSet == "commonMain") return false
        val platforms = sources.context.compilations
            .filterNot { compilation -> compilation.test }
            .filter { compilation -> sourceSet in compilation.sourceSets }
            .map { compilation -> compilation.name.substringBefore(':') }
        return platforms.isNotEmpty() && platforms.all { platform -> platform == "androidJvm" }
    }

    private fun isRegistrationSignature(sources: UnitSources, file: KoFileDeclaration, reference: String): Boolean {
        if (file.topLevelClasses().isNotEmpty() || file.objects(includeNested = false).isNotEmpty()) return false
        if (file.functions(includeNested = false).isNotEmpty() || file.properties(includeNested = false).isNotEmpty()) {
            return false
        }
        val declarations = file.interfaces(includeNested = false)
        val kind = sources.placementOf(file)?.kind
        return declarations.isNotEmpty() && declarations.all { declaration ->
            if (!declaration.isFrameworkRegistration(sources.kind, kind)) return@all false
            reference in declaration.frameworkRegistrationTypes()
        }
    }

    private fun isAllowedUiFramework(sources: UnitSources, file: KoFileDeclaration, reference: String): Boolean {
        val kind = sources.placementOf(file)?.kind
        val isAllowedCompose = sources.isComposeFile(file) == true &&
            kind in COMPOSE_KINDS &&
            UnitSources.isComposeImport(reference)
        val isAllowedDecompose = reference.startsWith(DECOMPOSE_PREFIX) && kind == Kind.ENTRY_POINT
        return isAllowedCompose || isAllowedDecompose
    }

    private fun isFrameworkExceptionBase(
        sources: UnitSources,
        file: KoFileDeclaration,
        reference: String
    ): Boolean {
        val isExceptionUnit = sources.kind == UnitKind.ENTRY_POINT ||
            (sources.context.platform && (sources.kind == UnitKind.IMPL || sources.kind == UnitKind.CORE))
        if (!isExceptionUnit || sources.placementOf(file)?.kind != Kind.MODEL) return false
        val name = reference.substringAfterLast('.')
        if (!EXCEPTION_NAME.matches(name)) return false
        val importDeclaration = file.imports.firstOrNull { declaration -> declaration.name == reference }
        val alias = importDeclaration?.alias?.name ?: name
        return file.topLevelClasses().any { declaration ->
            declaration.parents().any { parent -> parent.name == reference || parent.name == alias }
        }
    }

    private fun findPlatformViolations(sources: UnitSources, file: KoFileDeclaration): List<Violation> {
        if (!isChecked(sources, file)) return emptyList()
        val stateHolder = sources.placementOf(file)?.kindWord in STATE_HOLDER_WORDS
        return file.sourceReferences()
            .filter { importedName -> isPlatformReference(sources, importedName) }
            .filterNot { reference -> stateHolder && COMPOSE_UI_PREFIXES.any(reference::startsWith) }
            .filterNot { reference ->
                isRegistrationSignature(
                    sources,
                    file,
                    reference
                )
            }
            .filterNot { reference ->
                isAllowedUiFramework(
                    sources,
                    file,
                    reference
                )
            }
            .filterNot { reference ->
                isAllowedCoreIntegration(
                    sources,
                    file,
                    reference
                )
            }
            .filterNot { reference ->
                isFrameworkExceptionBase(
                    sources,
                    file,
                    reference
                )
            }
            .map { importedName ->
                val message = "$importedName is a platform type: keep it in a platform implementation or a " +
                    "technology package and map it to the model at their edge. " +
                    "Explicit api, model and usecase packages remain platform-free in every unit role " +
                    "(arch-package.md, Contracts and implementations)."
                sources.createViolation(
                    RULE,
                    file,
                    importedName,
                    message
                )
            }
    }

    private fun findStateHolderViolations(sources: UnitSources, file: KoFileDeclaration): List<Violation> {
        if (sources.placementOf(file)?.kindWord !in STATE_HOLDER_WORDS) return emptyList()
        return file.sourceReferences()
            .filter { reference -> COMPOSE_UI_PREFIXES.any(reference::startsWith) }
            .map { importedName ->
                val message = "$importedName is a Compose UI type: a state holder imports no UI framework type; " +
                    "keep it in a composable and pass the state holder's state to it " +
                    "(arch-package.md, Contracts and implementations)."
                sources.createViolation(
                    RULE,
                    file,
                    importedName,
                    message
                )
            }
    }

    override fun check(sources: UnitSources): List<Violation> {
        return sources.mainFiles.flatMap { file ->
            findPlatformViolations(
                sources,
                file
            ) + findStateHolderViolations(
                sources,
                file
            )
        }
    }

    private companion object {
        const val RULE = "PlatformImport"
        const val CORE_NAME = "core"
        const val DESIGN_SYSTEM_NAME = "ui"
        const val DECOMPOSE_PREFIX = "com.arkivanov."

        @JvmField
        val COMPOSE_KINDS = setOf(Kind.MODEL, Kind.ENTRY_POINT)

        @JvmField
        val STATE_HOLDER_WORDS = setOf(
            "viewmodel",
            "feature"
        )

        @JvmField
        val COMPOSE_UI_PREFIXES = listOf(
            "androidx.compose.",
            "org.jetbrains.compose."
        ).flatMap { root ->
            listOf(
                "animation",
                "foundation",
                "graphics",
                "material",
                "material3",
                "text",
                "ui"
            ).map { segment -> "$root$segment." }
        }

        @JvmField
        val EXCEPTION_NAME = Regex("""\w*(Exception|Error|Throwable)""")

        @JvmField
        val CHECKED_KINDS = setOf(
            Kind.MODEL,
            Kind.CONTRACT,
            Kind.USECASE
        )
    }
}
