package ru.astrainteractive.klibs.rules.konsist.check.model.util

import com.lemonappdev.konsist.api.declaration.type.KoTypeDeclaration

private val TYPE_NAME = Regex("""\b[A-Z]\w*\b""")

/**
 * The simple name of the type without nullability, type arguments or qualifier: `Jail` for `model.Jail?`.
 */
internal val KoTypeDeclaration.simpleName: String
    get() = text.removeSuffix("?").substringBefore('<').substringAfterLast('.')

/**
 * The name of the type and of the types it is nested in, outermost first, without package, nullability or type
 * arguments: `[TagDTO, Real]` for `model.TagDTO.Real?`.
 */
internal val KoTypeDeclaration.typePath: List<String>
    get() = typePathOf(text)

internal fun typePathOf(text: String): List<String> {
    val segments = text.removeSuffix("?").substringBefore('<').split('.').filter(String::isNotEmpty)
    return segments.dropLast(1).dropWhile { segment -> segment.first().isLowerCase() } +
        listOfNotNull(segments.lastOrNull())
}

/**
 * The containers of one type argument whose element is the subject of an extension: `Coloring` for
 * `List<Coloring>`.
 */
internal val SUBJECT_CONTAINER_TYPES = setOf(
    "Array",
    "Collection",
    "Flow",
    "Iterable",
    "List",
    "MutableCollection",
    "MutableIterable",
    "MutableList",
    "MutableSet",
    "MutableSharedFlow",
    "MutableStateFlow",
    "Sequence",
    "Set",
    "SharedFlow",
    "StateFlow",
)

private const val FUNCTION_SUBJECT = "Function"
private const val STAR_PROJECTION = "*"

internal const val UNBOUNDED_SUBJECT = "Any"

private fun isTypeParameter(type: ReceiverType, typeParameters: Map<String, String>): Boolean {
    return type is NamedType && type.arguments.isEmpty() && type.name in typeParameters
}

private fun isConcrete(type: ReceiverType, typeParameters: Map<String, String>): Boolean {
    return !isTypeParameter(type, typeParameters) && !(type is NamedType && type.name == STAR_PROJECTION)
}

private fun findFunctionSubject(type: FunctionType, typeParameters: Map<String, String>): String {
    val first = type.receiver ?: type.parameters.firstOrNull() ?: return FUNCTION_SUBJECT
    if (isTypeParameter(first, typeParameters)) return FUNCTION_SUBJECT
    return findSubjectOf(first, typeParameters)
}

private fun findNamedSubject(type: NamedType, typeParameters: Map<String, String>): String {
    if (isTypeParameter(type, typeParameters)) return typeParameters.getValue(type.name)
    val element = type.arguments.firstOrNull()
    if (type.name !in SUBJECT_CONTAINER_TYPES || element == null || !isConcrete(element, typeParameters)) {
        return type.name
    }
    return findSubjectOf(element, typeParameters)
}

private fun findSubjectOf(type: ReceiverType, typeParameters: Map<String, String>): String {
    return when (type) {
        is FunctionType -> findFunctionSubject(type, typeParameters)
        is NamedType -> findNamedSubject(type, typeParameters)
    }
}

private val SUBJECT_NAME = Regex("[\\p{L}_$][\\p{L}\\p{N}_$]*")

private val KEYWORDS = setOf(
    "as", "break", "by", "class", "context", "continue", "do", "else", "false", "for", "fun", "if", "in",
    "interface", "is", "null", "object", "out", "package", "return", "super", "suspend", "this", "throw",
    "true", "try", "typealias", "typeof", "val", "var", "vararg", "when", "where", "while",
)

/**
 * Whether [name] can name a util file: a Kotlin simple identifier (Unicode letters, digits and `_`, `$`), not a
 * keyword such as `in`, `out` or `context`.
 */
internal fun isSubjectName(name: String): Boolean = SUBJECT_NAME.matches(name) && name !in KEYWORDS

/**
 * The type an extension of the type [typeText] is named after, `util/<Subject>Ext.kt`, read from the parsed text
 * ([ReceiverTypeParser]) and so right at any nesting: the type itself; the subject of the element of a collection or
 * flow when that element is a concrete type (`Coloring` for `Collection<Coloring>?`, `List<List<Coloring>>` and
 * `List<(Coloring) -> Unit>`), else the container (`List` for `List<T>` and `List<*>`); the subject of a function
 * type's receiver, else of its first parameter (`Coloring` for `((Coloring) -> Unit)` and `Coloring.() -> Unit`),
 * `Function` when it has none or a type parameter first; the first upper bound of a bare type parameter
 * (`Comparable` for `T : Comparable<T>`, `Any` when unbounded). [typeParameters] maps each type parameter of the
 * function to that bound. The subject must be a valid name ([isSubjectName]): otherwise it falls back to the simple
 * name of the type itself, never a type parameter, and `null` when that is no valid name either.
 */
internal fun findSubject(typeText: String, typeParameters: Map<String, String>): String? {
    val subject = findSubjectOf(ReceiverTypeParser(typeText).parse(), typeParameters)
    if (isSubjectName(subject)) return subject
    val literal = typeText.removeSuffix("?").substringBefore('<').substringAfterLast('.')
    return literal.takeIf { name -> isSubjectName(name) && name !in typeParameters }
}

internal fun KoTypeDeclaration.findSubjectName(typeParameters: Map<String, String>): String? {
    return findSubject(text, typeParameters)
}

internal val KoTypeDeclaration.typeNames: Set<String>
    get() = TYPE_NAME.findAll(text).map(MatchResult::value).toSet()
