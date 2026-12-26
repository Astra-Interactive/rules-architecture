package ru.astrainteractive.klibs.rules.konsist.check.model.util

import com.lemonappdev.konsist.api.declaration.KoClassDeclaration
import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
import com.lemonappdev.konsist.api.declaration.KoFunctionDeclaration
import com.lemonappdev.konsist.api.declaration.KoInterfaceDeclaration
import com.lemonappdev.konsist.api.declaration.KoObjectDeclaration
import com.lemonappdev.konsist.api.declaration.KoPropertyDeclaration
import com.lemonappdev.konsist.api.provider.KoAnnotationProvider
import ru.astrainteractive.klibs.rules.core.technology.util.isTechnologyName
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.konsist.layout.model.Kind
import ru.astrainteractive.klibs.rules.konsist.layout.model.Vocabulary

internal val FRAMEWORK_PREFIXES: List<String> = listOf(
    "android.",
    "androidx.",
    "com.arkivanov.",
    "com.velocitypowered.",
    "io.ktor.",
    "io.papermc.",
    "net.fabricmc.",
    "net.md_5.",
    "net.minecraft.",
    "net.minecraftforge.",
    "net.neoforged.",
    "org.bukkit.",
    "org.jetbrains.exposed.",
    "org.jetbrains.compose.",
    "org.spigotmc."
)

private val SIMPLE_TYPE = Regex("""[A-Za-z_]\w*(?:\.[A-Za-z_]\w*)*""")

private fun KoObjectDeclaration.hasNonConstBehavior(): Boolean {
    if (!hasCompanionModifier) return true
    if (functions(includeNested = false).isNotEmpty()) return true
    return properties(includeNested = false).any { property -> !property.hasConstModifier }
}

private fun KoPropertyDeclaration.isPlainDataProperty(): Boolean {
    val isAbstractVal = isVal && !isInitialized && getter == null
    return isAbstractVal && type?.text?.contains("->") != true
}

private fun KoInterfaceDeclaration.hasPlainDataBody(): Boolean {
    if (functions(includeNested = false).isNotEmpty()) return false
    if (objects(includeNested = false).any(KoObjectDeclaration::hasNonConstBehavior)) return false
    return properties(includeNested = false).all(KoPropertyDeclaration::isPlainDataProperty)
}

private fun KoInterfaceDeclaration.countModelProperties(files: List<KoFileDeclaration>, visited: Set<String>): Int? {
    val qualifiedName = "${containingFile.packageName}.$name"
    if (qualifiedName in visited || !hasPlainDataBody()) return null
    val interfaces = files.flatMap { file -> file.interfaces(includeNested = false) }
    var count = properties(includeNested = false).size
    for (parent in parents()) {
        val parentName = containingFile.resolveTypeName(parent.name.substringBefore('<'))
        val declaration = interfaces.singleOrNull { candidate ->
            "${candidate.containingFile.packageName}.${candidate.name}" == parentName
        } ?: return null
        if (declaration.containingFile.packageName.substringAfterLast('.') != "model") return null
        count += declaration.countModelProperties(files, visited + qualifiedName) ?: return null
    }
    return count
}

internal fun KoInterfaceDeclaration.isDataShape(kind: Kind?, files: List<KoFileDeclaration>): Boolean {
    if (kind != Kind.MODEL) return false
    return (countModelProperties(files, emptySet()) ?: return false) > 0
}

internal fun KoInterfaceDeclaration.nestedDataTypeNames(): List<String> {
    val classes = classes(includeNested = false).filter { declaration ->
        declaration.hasDataModifier || declaration.hasEnumModifier || declaration.hasSealedModifier
    }
    val interfaces = interfaces(includeNested = false).filter(KoInterfaceDeclaration::hasSealedModifier)
    val objects = objects(includeNested = false).filter(KoObjectDeclaration::hasDataModifier)
    return classes.mapNotNull(KoClassDeclaration::fullyQualifiedName) +
        interfaces.mapNotNull(KoInterfaceDeclaration::fullyQualifiedName) +
        objects.mapNotNull(KoObjectDeclaration::fullyQualifiedName)
}

private fun KoFunctionDeclaration.frameworkParameterTypes(file: KoFileDeclaration): Set<String>? {
    if (hasSuspendModifier || hasReturnValue || isInitialized || parameters.isEmpty()) return null
    val resolved = parameters.map { parameter ->
        val typeName = parameter.type.text.trim().removeSuffix("?")
        if (!SIMPLE_TYPE.matches(typeName)) return null
        file.resolveTypeName(typeName)
    }
    val allFramework = resolved.all { reference -> FRAMEWORK_PREFIXES.any(reference::startsWith) }
    return resolved.toSet().takeIf { allFramework }
}

internal fun KoInterfaceDeclaration.frameworkRegistrationTypes(): Set<String> {
    if (parents().isNotEmpty() || properties(includeNested = false).isNotEmpty()) return emptySet()
    val functions = functions(includeNested = false)
    if (functions.isEmpty()) return emptySet()
    val perFunction = functions.map { function ->
        function.frameworkParameterTypes(containingFile) ?: return emptySet()
    }
    return perFunction.flatten().toSet()
}

internal fun KoInterfaceDeclaration.isFrameworkRegistration(unitKind: UnitKind, kind: Kind?): Boolean {
    if (unitKind == UnitKind.API || kind != Kind.ENTRY_POINT) return false
    return frameworkRegistrationTypes().isNotEmpty()
}

private fun KoAnnotationProvider.hasTechnologyAnnotation(file: KoFileDeclaration, vocabulary: Vocabulary): Boolean {
    return annotations.any { annotation ->
        val reference = file.resolveTypeName(annotation.text.removePrefix("@").substringBefore('(').trim())
        val isFramework = FRAMEWORK_PREFIXES.any(reference::startsWith)
        val technologySegments = reference.split('.').dropLast(1).filter { segment ->
            isTechnologyName(segment) || segment in vocabulary.technologyWords
        }
        isFramework && technologySegments.isNotEmpty()
    }
}

internal fun KoInterfaceDeclaration.isTechnologyBinding(vocabulary: Vocabulary): Boolean {
    if (hasTechnologyAnnotation(containingFile, vocabulary)) return true
    val functions = functions(includeNested = false)
    return functions.isNotEmpty() && functions.all { function ->
        function.hasTechnologyAnnotation(containingFile, vocabulary)
    }
}
