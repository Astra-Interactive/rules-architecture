package ru.astrainteractive.klibs.rules.konsist.check.model.util

/**
 * A receiver type read from its text: a named type with its type arguments, where `*` is the name of a star
 * projection, or a function type with its optional receiver and its parameters. Nullability, annotations, `suspend`,
 * parameter names, variance and redundant parentheses are not kept.
 */
internal sealed interface ReceiverType {
    companion object {
        const val UNBOUNDED_SUBJECT = "Any"
    }
}

internal data class NamedType(val name: String, val arguments: List<ReceiverType>) : ReceiverType

internal data class FunctionType(val receiver: ReceiverType?, val parameters: List<ReceiverType>) : ReceiverType
