package ru.astrainteractive.klibs.rules.core.unit.model

public enum class UnitKind(public val cliName: String) {
    ENTRY_POINT("entry-point"),
    API("api"),
    IMPL("impl"),
    TECHNOLOGY("technology"),
    UI("ui"),
    CORE("core"),
    FAKE("fake")
}
