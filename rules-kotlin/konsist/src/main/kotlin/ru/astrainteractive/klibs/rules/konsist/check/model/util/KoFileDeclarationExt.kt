package ru.astrainteractive.klibs.rules.konsist.check.model.util

import com.lemonappdev.konsist.api.declaration.KoClassDeclaration
import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
import com.lemonappdev.konsist.api.declaration.KoImportDeclaration
import com.lemonappdev.konsist.api.provider.KoNameProvider
import com.lemonappdev.konsist.api.provider.KoTextProvider
import java.io.File

private val NON_CODE = Regex(
    """\"\"\"[\s\S]*?\"\"\"|//[^\n]*|/\*[\s\S]*?\*/|\"(?:\\.|[^\"\\])*\"|'(?:\\.|[^'\\])*'"""
)
private const val FACTORY_NAME = "Factory"
private val QUALIFIED_REFERENCE =Regex("""\b(?:[a-z_]\w*\.)+[A-Za-z_]\w*(?:\.[A-Za-z_]\w*)*""")

/**
 * The code of this text: comments, string and character literals removed.
 */
internal fun String.withoutNonCode(): String = replace(NON_CODE, "")

internal val KoFileDeclaration.qualifiedReferences: Set<String>
    get() {
        val declarationsText = declarations()
            .filterIsInstance<KoTextProvider>()
            .joinToString(separator = "\n", transform = KoTextProvider::text)
        return QUALIFIED_REFERENCE.findAll(declarationsText.replace(NON_CODE, "")).map(MatchResult::value).toSet()
    }

internal val KoFileDeclaration.packageName: String
    get() = packagee?.name.orEmpty()

/**
 * The import as written: Konsist names a wildcard import by its package alone, this keeps the `.*`.
 */
internal val KoImportDeclaration.importedName: String
    get() = if (isWildcard) "$name.*" else name

internal val KoFileDeclaration.baseName: String
    get() = File(path).nameWithoutExtension

internal fun KoFileDeclaration.resolveTypeName(name: String): String {
    val imported = imports.firstOrNull { declaration ->
        (declaration.alias?.name ?: declaration.name.substringAfterLast('.')) == name
    }
    return imported?.name ?: if ('.' in name) name else "$packageName.$name"
}

internal fun KoFileDeclaration.sourceReferences(): Set<String> {
    val wildcardPackages = imports.filter(KoImportDeclaration::isWildcard).map(KoImportDeclaration::name)
    val qualified = qualifiedReferences.filterNot { reference ->
        wildcardPackages.any(reference::startsWith)
    }
    return imports.map(KoImportDeclaration::importedName).plus(qualified).toSet()
}

/**
 * Whether every use of [reference] in this file is a parameter type of a function of a `fun interface Factory`
 * nested in a contract of the file, which returns that enclosing contract: the runtime construction exception of
 * `unit-dependencies.md`, Inside a unit. A wildcard import names no type, so it never qualifies.
 */
internal fun KoFileDeclaration.isFactoryParameterOnly(reference: String): Boolean {
    if (reference.endsWith(".*")) return false
    val imported = imports.firstOrNull { declaration -> declaration.name == reference }
    val visibleName = imported?.alias?.name ?: reference.substringAfterLast('.')
    val usage = Regex("""\b${Regex.escape(visibleName)}\b""")
    val parameterTypes = interfaces(includeNested = false).flatMap { contract ->
        contract.interfaces(includeNested = false)
            .filter { nested -> nested.name == FACTORY_NAME && nested.hasFunModifier }
            .flatMap { factory -> factory.functions(includeNested = false) }
            .filter { function -> function.returnType?.text?.trim()?.removeSuffix("?") == contract.name }
            .flatMap { function -> function.parameters.map { parameter -> parameter.type.text } }
    }
    val factoryUses = parameterTypes.sumOf { type -> usage.findAll(type).count() }
    val declarationsText = declarations(includeNested = false, includeLocal = false)
        .filterNot { declaration -> declaration is KoImportDeclaration }
        .filterIsInstance<KoTextProvider>()
        .joinToString(separator = "\n", transform = KoTextProvider::text)
    val totalUses = usage.findAll(declarationsText.replace(NON_CODE, "")).count()
    return factoryUses > 0 && factoryUses == totalUses
}

internal fun KoFileDeclaration.topLevelClasses(): List<KoClassDeclaration> {
    return classes(includeNested = false, includeLocal = false)
}

internal fun KoFileDeclaration.topLevelClassAndObjectNames(): List<String> {
    return topLevelClasses().map(KoNameProvider::name) +
        objects(includeNested = false).map(KoNameProvider::name)
}

/**
 * Names of the classes, interfaces and objects at the top level of the file.
 */
internal fun KoFileDeclaration.topLevelTypeNames(): List<String> {
    return topLevelClassAndObjectNames() + interfaces(includeNested = false).map(KoNameProvider::name)
}

/**
 * Names of the declarations at the top level of the file: classes, interfaces, objects, functions, properties
 * and type aliases.
 */
internal fun KoFileDeclaration.topLevelNames(): List<String> {
    return topLevelTypeNames() +
        functions(includeNested = false, includeLocal = false).map(KoNameProvider::name) +
        properties(includeNested = false).map(KoNameProvider::name) +
        typeAliases.map(KoNameProvider::name)
}

/**
 * A fake must name its implemented contract and the types required by its override signatures, even when a
 * framework contract's context types live with the mechanism instead of in a product model package.
 */
internal fun KoFileDeclaration.isRequiredOverrideReference(reference: String, projectInterfaces: Set<String>): Boolean {
    val imported = imports.firstOrNull { declaration -> declaration.name == reference }
    val visibleName = imported?.alias?.name ?: reference.substringAfterLast('.')
    val implementsContract = reference in projectInterfaces && topLevelClasses().any { declaration ->
        declaration.parents().any { parent -> parent.name == visibleName }
    }
    if (implementsContract) return true
    val functionTypes = functions(includeNested = true, includeLocal = false)
        .filter { function -> function.hasOverrideModifier }
        .flatMap { function -> function.parameters.map { parameter -> parameter.type } + function.returnType }
    val propertyTypes = properties(includeNested = true)
        .filter { property -> property.hasOverrideModifier }
        .map { property -> property.type }
    return functionTypes.plus(propertyTypes).filterNotNull().any { type -> visibleName in type.typeNames }
}
