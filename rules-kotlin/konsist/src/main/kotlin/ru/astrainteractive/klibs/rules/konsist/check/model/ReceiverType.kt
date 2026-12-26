package ru.astrainteractive.klibs.rules.konsist.check.model

internal sealed interface ReceiverType {
    companion object {
        const val UNBOUNDED_SUBJECT = "Any"
    }
}

internal data class NamedType(val name: String, val arguments: List<ReceiverType>) : ReceiverType

internal data class FunctionType(val receiver: ReceiverType?, val parameters: List<ReceiverType>) : ReceiverType
