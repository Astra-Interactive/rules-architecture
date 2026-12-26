package ru.astrainteractive.klibs.rules.gradle.linter.model

import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind

internal data class UnitBuild(
    val unitKind: UnitKind,
    val platform: Boolean,
    val isMultiplatform: Boolean,
    val apiDependencies: List<String>,
    val exportedDependencies: Set<String>,
    val isPublished: Boolean,
    val isKotlin: Boolean,
    val explicitApiMode: String?,
    val platformDependencies: List<String>,
    val externalDependencies: List<ExternalDependency>
) {
    internal data class ExternalDependency(
        val coordinate: String,
        val configuration: String,
        val sourceSet: String?,
        val production: Boolean,
        val test: Boolean,
        val targetCompilations: Set<CompilationUse>
    ) {
        val compilationPlatforms: Set<String> = targetCompilations
            .filterNot(CompilationUse::test)
            .map(CompilationUse::platform)
            .toSet()

        constructor(
            coordinate: String,
            configuration: String,
            sourceSet: String?,
            production: Boolean,
            compilationPlatforms: Set<String>
        ) : this(
            coordinate,
            configuration,
            sourceSet,
            production,
            !production,
            compilationPlatforms.map { platform ->
                CompilationUse(
                    platform,
                    "fixture",
                    platform,
                    false
                )
            }.toSet()
        )
    }

    internal data class CompilationUse(
        val target: String,
        val compilation: String,
        val platform: String,
        val test: Boolean
    )

    constructor(
        unitKind: UnitKind,
        apiDependencies: List<String>,
        exportedDependencies: Set<String>,
        isPublished: Boolean,
        isKotlin: Boolean,
        explicitApiMode: String?,
        platformDependencies: List<String>
    ) : this(
        unitKind = unitKind,
        platform = false,
        isMultiplatform = false,
        apiDependencies = apiDependencies,
        exportedDependencies = exportedDependencies,
        isPublished = isPublished,
        isKotlin = isKotlin,
        explicitApiMode = explicitApiMode,
        platformDependencies = platformDependencies,
        externalDependencies = emptyList()
    )

    companion object {
        const val BUILD_FILE = "build.gradle.kts"
    }
}
