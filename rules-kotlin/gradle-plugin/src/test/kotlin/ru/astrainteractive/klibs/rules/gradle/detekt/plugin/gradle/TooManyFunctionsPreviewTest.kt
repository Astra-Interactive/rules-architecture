@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.gradle.detekt.plugin.gradle

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.gradle.fixture.IsolatedProjectsBuild
import java.io.File

class TooManyFunctionsPreviewTest {
    private fun lines(vararg entries: String): String = entries.joinToString(separator = "\n")

    private fun plainFunctions(count: Int, prefix: String): String {
        return (1..count).joinToString(separator = "\n") { index -> "fun $prefix$index() = Unit" }
    }

    private fun previewFunctions(count: Int, prefix: String, annotation: String = "Preview"): String {
        return (1..count).joinToString(separator = "\n") { index -> "@$annotation\nfun $prefix$index() = Unit" }
    }

    private fun libraryBuild(rootDirectory: File): IsolatedProjectsBuild {
        val moduleScript = """
            plugins {
                id("org.jetbrains.kotlin.jvm")
                id("ru.astrainteractive.klibs.rules.gradle.detekt")
            }
        """.trimIndent()
        return IsolatedProjectsBuild(rootDirectory)
            .online()
            .withRootBuildScript("")
            .withModule(name = "library", buildScript = moduleScript)
    }

    private fun IsolatedProjectsBuild.withAllowedPreviewFixtures(): IsolatedProjectsBuild {
        return withSourceFile(
            "library/src/main/kotlin/com/example/bare/BarePreviews.kt",
            lines(
                "package com.example.bare",
                "",
                "annotation class Preview",
                "",
                plainFunctions(15, "bare"),
                previewFunctions(4, "barePreview")
            )
        )
            .withSourceFile(
                "library/src/main/kotlin/com/example/tooling/preview/Preview.kt",
                lines("package com.example.tooling.preview", "", "annotation class Preview")
            )
            .withSourceFile(
                "library/src/main/kotlin/com/example/imported/ImportedPreviews.kt",
                lines(
                    "package com.example.imported",
                    "",
                    "import com.example.tooling.preview.Preview",
                    "",
                    plainFunctions(15, "imported"),
                    previewFunctions(4, "importedPreview")
                )
            )
            .withSourceFile(
                "library/src/main/kotlin/com/example/multi/MultiPreviews.kt",
                lines(
                    "package com.example.multi",
                    "",
                    "annotation class PreviewLightDark",
                    "",
                    "annotation class PreviewScreenSizes",
                    "",
                    plainFunctions(15, "multi"),
                    previewFunctions(2, "multiPreview", "PreviewLightDark"),
                    previewFunctions(1, "sizesPreview", "PreviewScreenSizes")
                )
            )
    }

    private fun IsolatedProjectsBuild.withRejectedPreviewFixtures(): IsolatedProjectsBuild {
        return withSourceFile(
            "library/src/main/kotlin/com/example/custom/CustomPreviews.kt",
            lines(
                "package com.example.custom",
                "",
                "annotation class DevicesPreview",
                "",
                plainFunctions(15, "custom"),
                previewFunctions(1, "customPreview", "DevicesPreview")
            )
        )
            .withSourceFile(
                "library/src/main/kotlin/com/example/over/OverPlain.kt",
                lines("package com.example.over", "", plainFunctions(16, "over"))
            )
            .withSourceFile(
                "library/src/main/kotlin/com/example/helper/HelperWithoutPreview.kt",
                lines(
                    "package com.example.helper",
                    "",
                    "annotation class Preview",
                    "",
                    plainFunctions(15, "helper"),
                    "fun OrderSummaryPreviewSheet() = Unit",
                    previewFunctions(4, "helperPreview")
                )
            )
    }

    private fun previewCountBuild(rootDirectory: File): IsolatedProjectsBuild {
        return libraryBuild(rootDirectory)
            .withAllowedPreviewFixtures()
            .withRejectedPreviewFixtures()
    }

    @Test
    fun GIVEN_previews_and_plain_functions_WHEN_detekt_runs_THEN_counts_only_the_functions_without_preview(
        @TempDir
        rootDirectory: File
    ) {
        val result = previewCountBuild(rootDirectory).runAndFail(":library:detektMain")

        assertTrue(
            result.output.contains("File 'OverPlain.kt' with '16' functions"),
            "sixteen plain functions were not reported:\n${result.output}"
        )
        assertTrue(
            result.output.contains("File 'HelperWithoutPreview.kt' with '16' functions"),
            "a preview helper without @Preview was not counted:\n${result.output}"
        )
        assertTrue(
            !result.output.contains("File 'BarePreviews.kt'"),
            "the previews were counted in a file with a bare @Preview:\n${result.output}"
        )
        assertTrue(
            !result.output.contains("File 'ImportedPreviews.kt'"),
            "the previews were counted in a file with an imported @Preview:\n${result.output}"
        )
        assertTrue(
            !result.output.contains("File 'MultiPreviews.kt'"),
            "a @PreviewLightDark or @PreviewScreenSizes function was counted:\n${result.output}"
        )
        assertTrue(
            result.output.contains("File 'CustomPreviews.kt' with '16' functions"),
            "a project's own preview annotation was excluded without being listed:\n${result.output}"
        )
    }

    @Test
    fun GIVEN_previews_with_arguments_stacked_annotations_and_qualified_name_WHEN_detekt_runs_THEN_counts_none(
        @TempDir
        rootDirectory: File
    ) {
        val build = libraryBuild(rootDirectory)
            .withSourceFile(
                "library/src/main/kotlin/com/example/tooling/preview/Preview.kt",
                lines(
                    "package com.example.tooling.preview",
                    "",
                    "annotation class Preview(val showBackground: Boolean = false)"
                )
            )
            .withSourceFile(
                "library/src/main/kotlin/com/example/stacked/StackedPreviews.kt",
                lines(
                    "package com.example.stacked",
                    "",
                    "import com.example.tooling.preview.Preview",
                    "",
                    "annotation class Composable",
                    "",
                    plainFunctions(15, "stacked"),
                    "@Composable",
                    "@Preview(showBackground = true)",
                    "fun composableFirst() = Unit",
                    "@Preview(showBackground = true)",
                    "@Composable",
                    "fun previewFirst() = Unit",
                    "@com.example.tooling.preview.Preview",
                    "fun qualified() = Unit"
                )
            )
            .withSourceFile(
                "library/src/main/kotlin/com/example/over/OverPlain.kt",
                lines("package com.example.over", "", plainFunctions(16, "over"))
            )

        val result = build.runAndFail(":library:detektMain")

        assertTrue(
            result.output.contains("File 'OverPlain.kt' with '16' functions"),
            "the rule was not active:\n${result.output}"
        )
        assertTrue(
            !result.output.contains("File 'StackedPreviews.kt'"),
            "a preview with arguments, stacked annotations or a qualified name was counted:\n${result.output}"
        )
    }

    @Test
    fun GIVEN_project_config_listing_its_own_preview_annotation_WHEN_detekt_runs_THEN_does_not_count_it(
        @TempDir
        rootDirectory: File
    ) {
        val build = libraryBuild(rootDirectory)
            .withSourceFile(
                "config/detekt/detekt.yml",
                """
                    complexity:
                      TooManyFunctions:
                        ignoreAnnotatedFunctions: [ 'Preview', 'DevicesPreview' ]
                """.trimIndent()
            )
            .withSourceFile(
                "library/src/main/kotlin/com/example/custom/CustomPreviews.kt",
                lines(
                    "package com.example.custom",
                    "",
                    "annotation class DevicesPreview",
                    "",
                    plainFunctions(15, "custom"),
                    previewFunctions(2, "customPreview", "DevicesPreview")
                )
            )
            .withSourceFile(
                "library/src/main/kotlin/com/example/over/OverPlain.kt",
                lines("package com.example.over", "", plainFunctions(16, "over"))
            )

        val result = build.runAndFail(":library:detektMain")

        assertTrue(
            result.output.contains("File 'OverPlain.kt' with '16' functions"),
            "the project config did not keep the rule active:\n${result.output}"
        )
        assertTrue(
            !result.output.contains("File 'CustomPreviews.kt'"),
            "the listed project annotation was counted:\n${result.output}"
        )
    }
}
