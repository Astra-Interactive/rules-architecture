package ru.astrainteractive.klibs.rules.konsist.layout.model

internal data class Vocabulary(
    val entryPointWords: Set<String>,
    val technologyWords: Set<String>,
    val extensionKinds: Set<String>,
    val roleKinds: Set<String>
)
