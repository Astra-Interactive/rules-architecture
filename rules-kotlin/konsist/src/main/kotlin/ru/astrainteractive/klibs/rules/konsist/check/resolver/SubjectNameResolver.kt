package ru.astrainteractive.klibs.rules.konsist.check.resolver

import ru.astrainteractive.klibs.rules.konsist.check.model.FunctionType
import ru.astrainteractive.klibs.rules.konsist.check.model.NamedType
import ru.astrainteractive.klibs.rules.konsist.check.model.ReceiverType
import ru.astrainteractive.klibs.rules.konsist.check.parser.ReceiverTypeParser

internal class SubjectNameResolver {
    private fun isTypeParameter(type: ReceiverType, typeParameters: Map<String, String>): Boolean {
        return type is NamedType && type.arguments.isEmpty() && type.name in typeParameters
    }

    private fun isConcrete(type: ReceiverType, typeParameters: Map<String, String>): Boolean {
        return !isTypeParameter(type, typeParameters) && !(type is NamedType && type.name == "*")
    }

    private fun findFunctionSubject(type: FunctionType, typeParameters: Map<String, String>): String {
        val functionSubject = "Function"
        val first = type.receiver ?: type.parameters.firstOrNull() ?: return functionSubject
        if (isTypeParameter(first, typeParameters)) return functionSubject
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

    private fun isSubjectName(name: String): Boolean = SUBJECT_NAME.matches(name) && name !in KEYWORDS

    fun resolve(typeText: String, typeParameters: Map<String, String>): String? {
        val subject = findSubjectOf(ReceiverTypeParser(typeText).parse(), typeParameters)
        if (isSubjectName(subject)) return subject
        val literal = typeText.removeSuffix("?").substringBefore('<').substringAfterLast('.')
        return literal.takeIf { name -> isSubjectName(name) && name !in typeParameters }
    }

    private companion object {
        @JvmField
        val SUBJECT_CONTAINER_TYPES = setOf(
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

        @JvmField
        val SUBJECT_NAME = Regex("""[\p{L}_$][\p{L}\p{N}_$]*""")

        @JvmField
        val KEYWORDS = (
            "as break by class context continue do else false for fun if in interface is null object out " +
                "package return super suspend this throw true try typealias typeof val var vararg when where while"
            ).split(' ').toSet()
    }
}
