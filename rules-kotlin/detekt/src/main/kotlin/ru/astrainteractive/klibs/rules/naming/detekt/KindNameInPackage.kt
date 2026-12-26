package ru.astrainteractive.klibs.rules.naming.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import org.jetbrains.kotlin.analysis.api.analyze
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtTypeAlias
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.detekt.util.isDomainModelPackage
import ru.astrainteractive.klibs.rules.detekt.util.projectTechnologyWords
import ru.astrainteractive.klibs.rules.detekt.util.unitContextOrNull
import dev.detekt.api.config as ruleConfig

/**
 * Reports a type name that carries a kind word its package does not allow:
 * - the word `Service` in a type name outside a `service` package, whatever the unit: a pure rule is a `util`
 *   function and a capability a technology provides is a contract named for its role, so only a component the
 *   platform runs on its own lifecycle carries the word (`arch-domain.md`, Domain service). A type that subclasses
 *   a platform service is not reported for the word: a resolved platform-service supertype, or, without
 *   resolution, a declared supertype whose simple name ends in `Service` (`: Service()`, `: LifecycleService()`);
 *   its placement stays with the platform-service report and `EntryPointShape`;
 * - a resolved platform service outside `service`, except in an entry-point unit. Names alone never establish
 *   this role; consumers can extend the known base types and annotations for their framework. A type that is both
 *   gets this one finding;
 * - an interface in an `api` package named `…Api`, `…Dao`, `…Storage` or `…Krate` outside a technology unit:
 *   the data contract is `<Aggregate>Repository` (`arch-domain.md`, Repository);
 * - the `Model` or `Entity` suffix in a `model` package, unless a technology word (`exposed`, `room`, `table`, ...)
 *   precedes it in the package path, where a technology keeps its own representation;
 * - the `Helper`, `Util`, `Utils`, `Manager` and `Controller` suffixes anywhere: a class with behaviour has a role,
 *   and the role names it.
 *
 * A `typealias` name is checked like a declared type for the forbidden suffixes, the word `Service` and the
 * `Model` or `Entity` suffix; platform-service and repository-contract findings need a declared type.
 */
internal class KindNameInPackage(config: Config) : Rule(config, DESCRIPTION), RequiresAnalysisApi {
    private val technologyWords: List<String> by ruleConfig(emptyList())
    private val serviceBaseTypes: List<String> by ruleConfig(emptyList())
    private val serviceAnnotations: List<String> by ruleConfig(emptyList())
    private val allTechnologyWords: List<String> by lazy { config.projectTechnologyWords(technologyWords) }

    private fun serviceEvidence(classOrObject: KtClassOrObject): String? {
        return analyze(classOrObject) {
            val symbol = classOrObject.classSymbol ?: return@analyze null
            val type = symbol.defaultType
            val base = (SERVICE_BASE_TYPES + serviceBaseTypes).firstOrNull { name ->
                type.isSubtypeOf(ClassId.topLevel(FqName(name)))
            }
            if (base != null) return@analyze "subtype of $base"
            val annotations = symbol.annotations.mapNotNull { annotation ->
                annotation.classId?.asSingleFqName()?.asString()
            }
            (SERVICE_ANNOTATIONS + serviceAnnotations).firstOrNull(annotations::contains)?.let { name -> "@$name" }
        }
    }

    private fun serviceViolation(classOrObject: KtClassOrObject, name: String, segments: List<String>): String? {
        if (SERVICE_SEGMENT in segments) return null
        if (config.unitContextOrNull()?.kind == UnitKind.ENTRY_POINT) return null
        val evidence = serviceEvidence(classOrObject) ?: return null
        return "Place '$name' in a service package or the platform entry point: recognized as $evidence. " +
            "Service detection covers known types and annotations only; extend serviceBaseTypes/serviceAnnotations " +
            "with fully qualified names for another framework. An unrecognized type is not proven to be a domain value."
    }

    private fun extendsPlatformService(classOrObject: KtClassOrObject): Boolean {
        val declared = classOrObject.superTypeListEntries.any { entry ->
            val supertype = entry.typeReference?.text.orEmpty().substringBefore('<').substringAfterLast('.')
            supertype.endsWith(SERVICE_WORD_TEXT)
        }
        return declared || serviceEvidence(classOrObject) != null
    }

    private fun serviceWordViolation(classOrObject: KtClassOrObject?, name: String, segments: List<String>): String? {
        if (SERVICE_SEGMENT in segments || !SERVICE_WORD.containsMatchIn(name)) return null
        if (classOrObject != null && extendsPlatformService(classOrObject)) return null
        return "Remove the word Service from '$name': a pure rule is a util function and a capability a " +
            "technology provides is a contract named for its role; only a component the platform runs on its " +
            "own lifecycle is named Service, and it lives in a service package (arch-domain.md, Domain service)."
    }

    private fun repositoryNameViolation(classOrObject: KtClassOrObject, name: String, segments: List<String>): String? {
        val isContract = classOrObject is KtClass && classOrObject.isInterface()
        if (!isContract || segments.lastOrNull() != API_SEGMENT) return null
        if (config.unitContextOrNull()?.kind == UnitKind.TECHNOLOGY) return null
        val suffix = VAGUE_CONTRACT_SUFFIXES.firstOrNull(name::endsWith) ?: return null
        return "Name the data contract '$name' <Aggregate>Repository: '$suffix' is not a name for it, and Krate " +
            "stays for an implementation that is a krate (domain-shape.md, Repository contract names)."
    }

    private fun roleSuffixViolations(name: String): List<String> {
        return ROLELESS_SUFFIXES
            .filter(name::endsWith)
            .map { suffix -> "Name '$name' after its role instead of the '$suffix' suffix." }
    }

    private fun modelSuffixViolations(name: String, segments: List<String>): List<String> {
        if (!isDomainModelPackage(segments, allTechnologyWords)) return emptyList()
        return MODEL_SUFFIXES
            .filter(name::endsWith)
            .map { suffix -> "Remove the '$suffix' suffix from the domain type '$name'." }
    }

    private fun findViolations(classOrObject: KtClassOrObject, name: String, segments: List<String>): List<String> {
        return buildList {
            addAll(roleSuffixViolations(name))
            val platformService = serviceViolation(
                classOrObject = classOrObject,
                name = name,
                segments = segments
            )
            val serviceFailure = platformService ?: serviceWordViolation(
                classOrObject = classOrObject,
                name = name,
                segments = segments
            )
            serviceFailure?.let(::add)
            repositoryNameViolation(
                classOrObject = classOrObject,
                name = name,
                segments = segments
            )?.let(::add)
            addAll(modelSuffixViolations(name, segments))
        }
    }

    private fun findAliasViolations(name: String, segments: List<String>): List<String> {
        return buildList {
            addAll(roleSuffixViolations(name))
            serviceWordViolation(
                classOrObject = null,
                name = name,
                segments = segments
            )?.let(::add)
            addAll(modelSuffixViolations(name, segments))
        }
    }

    override fun visitClassOrObject(classOrObject: KtClassOrObject) {
        super.visitClassOrObject(classOrObject)
        val name = classOrObject.name ?: return
        val segments = classOrObject.containingKtFile.packageFqName.pathSegments().map(Name::asString)
        findViolations(
            classOrObject = classOrObject,
            name = name,
            segments = segments
        ).forEach { message ->
            report(Finding(Entity.from(classOrObject), message))
        }
    }

    override fun visitTypeAlias(typeAlias: KtTypeAlias) {
        super.visitTypeAlias(typeAlias)
        val name = typeAlias.name ?: return
        val segments = typeAlias.containingKtFile.packageFqName.pathSegments().map(Name::asString)
        findAliasViolations(name, segments).forEach { message ->
            report(Finding(Entity.from(typeAlias), message))
        }
    }

    private companion object {
        const val SERVICE_SEGMENT = "service"
        const val API_SEGMENT = "api"
        const val SERVICE_WORD_TEXT = "Service"

        /** The word `Service` in a camel-case name: not the start of a longer word, `Services` only at the end. */
        @JvmField
        val SERVICE_WORD = Regex("Service(?:s\\z|(?![a-z]))")

        @JvmField
        val VAGUE_CONTRACT_SUFFIXES = listOf(
            "Api",
            "Dao",
            "Krate",
            "Storage"
        )

        @JvmField
        val MODEL_SUFFIXES = listOf("Model", "Entity")

        @JvmField
        val SERVICE_BASE_TYPES = listOf(
            "android.app.Service",
            "ru.astrainteractive.astralibs.service.Service"
        )

        @JvmField
        val SERVICE_ANNOTATIONS = listOf("com.intellij.openapi.components.Service")

        @JvmField
        val ROLELESS_SUFFIXES = listOf(
            "Helper",
            "Util",
            "Utils",
            "Manager",
            "Controller"
        )
        const val DESCRIPTION = "Kind words in a type name match the package that holds the type."
    }
}
