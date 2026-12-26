package ru.astrainteractive.klibs.rules.konsist.check.placement.konsist

import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
import com.lemonappdev.konsist.api.declaration.KoFunctionDeclaration
import com.lemonappdev.konsist.api.declaration.KoImportDeclaration
import com.lemonappdev.konsist.api.declaration.KoInterfaceDeclaration
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.check.konsist.ArchitectureCheck
import ru.astrainteractive.klibs.rules.konsist.check.konsist.UnitSources
import ru.astrainteractive.klibs.rules.konsist.check.model.ReceiverType
import ru.astrainteractive.klibs.rules.konsist.check.model.Violation
import ru.astrainteractive.klibs.rules.konsist.check.model.util.nestedDataTypeNames
import ru.astrainteractive.klibs.rules.konsist.check.model.util.packageName
import ru.astrainteractive.klibs.rules.konsist.check.model.util.signatureTypeTexts
import ru.astrainteractive.klibs.rules.konsist.check.model.util.simpleName
import ru.astrainteractive.klibs.rules.konsist.check.model.util.topLevelClasses
import ru.astrainteractive.klibs.rules.konsist.check.model.util.topLevelTypeNames
import ru.astrainteractive.klibs.rules.konsist.check.model.util.withoutNonCode
import ru.astrainteractive.klibs.rules.konsist.check.resolver.SubjectNameResolver
import ru.astrainteractive.klibs.rules.konsist.layout.model.Kind

/**
 * Checks `util` both ways: a `util` package holds functions, never a class, an interface or an object, and none of
 * them names a contract of the project as its receiver, a parameter, a context parameter or a type-parameter bound
 * (`Repo?`, `List<Repo>` and a type alias of one included; a data type nested in a contract is no contract), and
 * none calls one: the code of its body names a contract, or uses a top-level property of the file whose declared
 * type is one (`arch-package.md`, Concepts and kinds 3); and an extension function is never in the file of its
 * receiver type. It has two homes (`arch-package.md`, Files): a step of one class's algorithm is a `private` member of
 * that class, a general operation is `util/<Subject>Ext.kt` of the level. The subject is the one `findSubject` derives,
 * shared with `UtilFileName`: the receiver type; the innermost concrete element of a collection or flow
 * (`Collection<Coloring>` goes to `ColoringExt.kt`); the receiver of a function type, else its first parameter type,
 * `Function` when there is none or a type parameter comes first; the first upper bound of a bare type parameter,
 * `Any` when unbounded. Two exceptions: a `private` extension in a Compose composable file whose receiver is a
 * Compose or UI type (it resolves to `androidx.compose` or `org.jetbrains.compose`: an explicit import, a fully
 * qualified name or a wildcard import of such a package; `DrawScope`, `Modifier`: a step of that composable; an
 * extension of any other type, project, library, standard or unresolved, is a general operation and goes to `util`,
 * `compose.kt.md`), and any extension in a UI kind the project lists in `extensionKinds` (`slot`, where
 * `fun SlotContext.backSlot()` in `BackSlot.kt` is the slot itself).
 */
internal class UtilShape : ArchitectureCheck {
    override val unitKinds: Set<UnitKind> = UnitKind.entries.toSet()

    private fun typesInUtil(sources: UnitSources, file: KoFileDeclaration): List<Violation> {
        val declarations = file.topLevelClasses() + file.interfaces(includeNested = false) +
            file.objects(includeNested = false)
        return declarations.map { declaration ->
            val message = "Move ${declaration.name} out of util: util holds functions only, a class goes to the " +
                "kind its role names."
            sources.createViolation(
                RULE,
                file,
                declaration,
                declaration.name,
                message
            )
        }
    }

    private fun resolveCandidates(file: KoFileDeclaration, reference: String): List<String> {
        val head = reference.substringBefore('.')
        val nested = reference.removePrefix(head)
        if (head.first().isLowerCase()) return listOf(reference)
        val explicit = file.imports
            .filter { declaration ->
                val visibleName = declaration.alias?.name ?: declaration.name.substringAfterLast('.')
                !declaration.isWildcard && visibleName == head
            }
            .map(KoImportDeclaration::name)
        val wildcard = file.imports.filter(KoImportDeclaration::isWildcard)
            .map { declaration -> "${declaration.name}.$head" }
        val candidates = explicit.ifEmpty { wildcard.plus("${file.packageName}.$head") }
        return candidates.map { name -> name + nested }
    }

    private fun findContractType(file: KoFileDeclaration, typeText: String, contracts: Set<String>): String? {
        return TYPE_REFERENCE.findAll(typeText)
            .map(MatchResult::value)
            .flatMap { reference -> resolveCandidates(file, reference) }
            .firstOrNull { name -> name in contracts }
    }

    private fun findProjectContracts(sources: UnitSources): Set<String> {
        val mainContracts = sources.mainFiles.filter { file -> sources.placementOf(file)?.kind == Kind.CONTRACT }
        val dependencyContracts = sources.dependencyFiles.filter { file ->
            Kind.fromSegment(file.packageName.substringAfterLast('.'), sources.layout.vocabulary) == Kind.CONTRACT
        }
        val interfaces = mainContracts.plus(dependencyContracts)
            .flatMap { file -> file.interfaces(includeNested = true) }
        val dataTypes = interfaces.flatMap(KoInterfaceDeclaration::nestedDataTypeNames).toSet()
        val contracts = interfaces.mapNotNull(KoInterfaceDeclaration::fullyQualifiedName)
            .filterNot { name -> dataTypes.any { dataType -> name == dataType || name.startsWith("$dataType.") } }
            .toSet()
        val aliases = sources.mainFiles.plus(sources.dependencyFiles).flatMap { file ->
            file.typeAliases
                .filter { alias ->
                    val contract = findContractType(
                        file,
                        alias.type.text,
                        contracts
                    )
                    contract != null
                }
                .map { alias -> "${file.packageName}.${alias.name}".trimStart('.') }
        }
        return contracts + aliases
    }

    private fun findContractCall(
        file: KoFileDeclaration,
        function: KoFunctionDeclaration,
        contracts: Set<String>
    ): String? {
        val code = function.text.withoutNonCode()
        val namedContract = findContractType(
            file,
            code,
            contracts
        )
        if (namedContract != null) return namedContract
        val parameterNames = function.parameters.map { parameter -> parameter.name }.toSet()
        return file.properties(includeNested = false).firstNotNullOfOrNull { property ->
            val propertyType = property.type?.text ?: return@firstNotNullOfOrNull null
            val contract = findContractType(
                file,
                propertyType,
                contracts
            ) ?: return@firstNotNullOfOrNull null
            val isUsed = property.name !in parameterNames && Regex("""\b${Regex.escape(property.name)}\b""")
                .containsMatchIn(code)
            contract.takeIf { isUsed }
        }
    }

    private fun checkContractParameters(
        sources: UnitSources,
        file: KoFileDeclaration,
        contracts: Set<String>
    ): List<Violation> {
        return file.functions(includeNested = false, includeLocal = false).mapNotNull { function ->
            val receiverType = function.receiverType
            val signatureContract = function.signatureTypeTexts().firstNotNullOfOrNull { typeText ->
                findContractType(
                    file,
                    typeText,
                    contracts
                )
            }
            val contract = signatureContract ?: findContractCall(
                file,
                function,
                contracts
            ) ?: return@mapNotNull null
            val subject = if (receiverType == null) function.name else "${receiverType.simpleName}.${function.name}"
            val message = if (signatureContract == null) {
                "Move ${function.name} out of util: a util function calls a contract " +
                    "(${contract.substringAfterLast('.')}); $FLOW_HINT"
            } else {
                "Move ${function.name} out of util: a util function takes no contract " +
                    "(${contract.substringAfterLast('.')}); $FLOW_HINT"
            }
            sources.createViolation(
                RULE,
                file,
                function,
                subject,
                message
            )
        }
    }

    private fun isComposableFile(file: KoFileDeclaration): Boolean {
        return file.functions(includeNested = false, includeLocal = false)
            .any { function -> function.hasAnnotationWithName(COMPOSABLE) }
    }

    private fun findReceiverOrigin(
        file: KoFileDeclaration,
        receiver: String,
        projectTypes: Set<String>
    ): ReceiverOrigin {
        if (receiver in projectTypes) return ReceiverOrigin.PROJECT
        val explicitImport = file.imports.singleOrNull { declaration ->
            val alias = declaration.alias
            val visibleName = if (alias == null) declaration.name.substringAfterLast('.') else alias.name
            !declaration.isWildcard && visibleName == receiver
        }
        if (explicitImport != null) {
            return when {
                explicitImport.name in projectTypes -> ReceiverOrigin.PROJECT
                UI_PACKAGES.any { prefix -> explicitImport.name.startsWith(prefix) } -> ReceiverOrigin.UI
                else -> ReceiverOrigin.OTHER
            }
        }
        val wildcards = file.imports.filter { declaration -> declaration.isWildcard }
        val isProjectType = "${file.packageName}.$receiver" in projectTypes ||
            wildcards.any { declaration -> "${declaration.name}.$receiver" in projectTypes }
        val isComposeWildcard = receiver !in LIBRARY_TYPES &&
            wildcards.any { declaration -> UI_PACKAGES.any { prefix -> "${declaration.name}.".startsWith(prefix) } }
        return when {
            isProjectType -> ReceiverOrigin.PROJECT
            isComposeWildcard || UI_PACKAGES.any { prefix -> receiver.startsWith(prefix) } -> ReceiverOrigin.UI
            else -> ReceiverOrigin.OTHER
        }
    }

    private fun findTypeParameterBounds(function: KoFunctionDeclaration): Map<String, String> {
        val parameters = function.typeParameters.associateBy { parameter ->
            parameter.name.substringBefore(':').trim().substringAfterLast(' ')
        }
        val unbounded = parameters.mapValues { ReceiverType.UNBOUNDED_SUBJECT }
        val resolver = SubjectNameResolver()
        return parameters.mapValues { entry ->
            entry.value.upperBounds.firstOrNull()
                ?.let { bound -> resolver.resolve(bound.text, unbounded) }
                ?: ReceiverType.UNBOUNDED_SUBJECT
        }
    }

    private fun extensionsOutsideUtil(
        sources: UnitSources,
        file: KoFileDeclaration,
        projectTypes: Set<String>
    ): List<Violation> {
        val allowsPrivateExtensions = isComposableFile(file)
        val resolver = SubjectNameResolver()
        return file.functions(includeNested = false, includeLocal = false).mapNotNull { function ->
            val receiverType = function.receiverType ?: return@mapNotNull null
            val declaredReceiver = receiverType.text.substringBefore('<').removeSuffix("?")
            val origin = findReceiverOrigin(
                file,
                declaredReceiver,
                projectTypes
            )
            val isPrivateInComposableFile = allowsPrivateExtensions && function.hasPrivateModifier
            if (isPrivateInComposableFile && origin == ReceiverOrigin.UI) return@mapNotNull null
            val receiver = receiverType.simpleName
            val subject = resolver.resolve(receiverType.text, findTypeParameterBounds(function))
            val destination = if (subject == null) "util of the level" else "util/${subject}Ext.kt of the level"
            val naming = if (subject == null) {
                ""
            } else {
                " The file is named after its subject: the receiver type, the element type of a collection or " +
                    "flow, or the first parameter type of a function type."
            }
            val message = if (isPrivateInComposableFile && origin == ReceiverOrigin.PROJECT) {
                "Move the extension $receiver.${function.name} to $destination: a function " +
                    "over a project type goes to util of the level by the domain rule, never into a composable " +
                    "file (compose.kt.md)."
            } else {
                "Move the extension $receiver.${function.name}: a step of its class → a private member of that " +
                    "class; a general operation → $destination (arch-package.md, Files).$naming"
            }
            sources.createViolation(
                RULE,
                file,
                function,
                "$receiver.${function.name}",
                message
            )
        }
    }

    override fun check(sources: UnitSources): List<Violation> {
        val projectTypes = sources.mainFiles.plus(sources.dependencyFiles).flatMap { file ->
            file.topLevelTypeNames().map { name -> "${file.packageName}.$name".trimStart('.') }
        }.toSet()
        val contracts = findProjectContracts(sources)
        return sources.mainFiles.flatMap { file ->
            val placement = sources.placementOf(file) ?: return@flatMap emptyList()
            when (placement.kind) {
                Kind.UTIL -> typesInUtil(sources, file) + checkContractParameters(
                    sources,
                    file,
                    contracts
                )
                else -> if (
                    sources.context.publishedLibrary ||
                    placement.kindWord == DECORATOR_WORD ||
                    placement.kindWord in sources.layout.vocabulary.extensionKinds
                ) {
                    emptyList()
                } else {
                    extensionsOutsideUtil(
                        sources,
                        file,
                        projectTypes
                    )
                }
            }
        }
    }

    private enum class ReceiverOrigin { PROJECT, UI, OTHER }

    private companion object {
        const val RULE = "UtilShape"
        const val DECORATOR_WORD = "decorator"
        const val FLOW_HINT = "a flow over a contract is a use case, a single call is made by the caller " +
            "(arch-package.md, Concepts and kinds 3)."
        const val COMPOSABLE = "Composable"

        @JvmField
        val UI_PACKAGES = listOf("androidx.compose.", "org.jetbrains.compose.")

        @JvmField
        val TYPE_REFERENCE = Regex("""\b[A-Za-z_]\w*(?:\.[A-Za-z_]\w*)*""")

        @JvmField
        val LIBRARY_TYPES = setOf(
            "Any",
            "Array",
            "Boolean",
            "Byte",
            "Char",
            "CharSequence",
            "Collection",
            "Double",
            "Float",
            "Flow",
            "Int",
            "Iterable",
            "List",
            "Long",
            "Map",
            "MutableCollection",
            "MutableIterable",
            "MutableList",
            "MutableMap",
            "MutableSet",
            "MutableSharedFlow",
            "MutableStateFlow",
            "Number",
            "Pair",
            "Sequence",
            "Set",
            "SharedFlow",
            "Short",
            "StateFlow",
            "String",
            "Triple",
            "Unit",
        )
    }
}
