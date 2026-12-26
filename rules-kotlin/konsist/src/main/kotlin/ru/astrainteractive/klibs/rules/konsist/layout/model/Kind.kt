package ru.astrainteractive.klibs.rules.konsist.layout.model

import ru.astrainteractive.klibs.rules.core.technology.util.TECHNOLOGY_NAMES

internal enum class Kind(val words: Set<String>) {
    MODEL(setOf("model")),
    CONTRACT(setOf("api")),
    USECASE(setOf("usecase")),
    UTIL(setOf("util")),
    DI(setOf("di")),
    FAKE(setOf("fake")),
    THEME(setOf("theme")),
    IMPLEMENTATION(
        TECHNOLOGY_NAMES + setOf(
            "decorator",
            "entity",
            "stub",
            "table",
        )
    ),
    ENTRY_POINT(
        setOf(
            "command",
            "component",
            "composable",
            "context",
            "error",
            "event",
            "expansion",
            "feature",
            "gui",
            "job",
            "menu",
            "migration",
            "route",
            "screen",
            "service",
            "slot",
            "viewmodel",
            "warmup",
        )
    ),
    ROLE(
        setOf(
            "policy",
            "strategy",
            "builder",
            "pipeline",
            "codec",
            "parser",
            "formatter",
            "resolver",
            "paginator",
            "spec",
        )
    );

    companion object {
        const val COMPOSABLE_WORD = "composable"

        val FORBIDDEN_WORDS: Set<String> = setOf(
            "adapter",
            "aggregate",
            "application",
            "common",
            "controller",
            "dao",
            "domain",
            "dto",
            "entrypoint",
            "enum",
            "exception",
            "factory",
            "helpers",
            "impl",
            "in",
            "inbound",
            "infrastructure",
            "internal",
            "misc",
            "out",
            "outbound",
            "port",
            "presentation",
            "repository",
            "shared",
            "spi",
            "type",
            "ui",
            "validation",
            "valueobject",
        )

        fun fromSegment(segment: String, vocabulary: Vocabulary): Kind? {
            return when (segment) {
                in vocabulary.entryPointWords -> ENTRY_POINT
                in vocabulary.technologyWords -> IMPLEMENTATION
                in vocabulary.roleKinds -> ROLE
                else -> entries.find { kind -> segment in kind.words }
            }
        }
    }
}
