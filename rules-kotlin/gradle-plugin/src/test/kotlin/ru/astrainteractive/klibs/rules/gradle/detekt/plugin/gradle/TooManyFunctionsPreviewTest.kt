@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.gradle.detekt.plugin.gradle

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.gradle.fixture.IsolatedProjectsBuild
import java.io.File

class TooManyFunctionsPreviewTest {
    private fun plainFunctions(count: Int, prefix: String): String {
        return (1..count).joinToString(separator = "\n") { index -> "fun $prefix$index() = Unit" }
    }

    private fun previewFunctions(count: Int, prefix: String, annotation: String = "Preview"): String {
        return (1..count).joinToString(separator = "\n") { index -> "@$annotation\nfun $prefix$index() = Unit" }
    }

    @Test
    fun GIVEN_previews_and_plain_functions_WHEN_detekt_runs_THEN_counts_only_the_functions_without_preview(
        @TempDir
        rootDirectory: File
    ) {
        val moduleScript = """
            plugins {
                id("org.jetbrains.kotlin.jvm")
                id("ru.astrainteractive.klibs.rules.gradle.detekt")
            }
        """.trimIndent()
        val build = IsolatedProjectsBuild(rootDirectory)
            .online()
            .withRootBuildScript("")
            .withModule(name = "library", buildScript = moduleScript)
            .withSourceFile(
                "library/src/main/kotlin/com/example/bare/BarePreviews.kt",
                "package com.example.bare\n\nannotation class Preview\n\n" +
                    "${plainFunctions(11, "bare")}\n${previewFunctions(4, "barePreview")}\n"
            )
            .withSourceFile(
                "library/src/main/kotlin/com/example/tooling/preview/Preview.kt",
                "package com.example.tooling.preview\n\nannotation class Preview\n"
            )
            .withSourceFile(
                "library/src/main/kotlin/com/example/imported/ImportedPreviews.kt",
                "package com.example.imported\n\nimport com.example.tooling.preview.Preview\n\n" +
                    "${plainFunctions(11, "imported")}\n${previewFunctions(4, "importedPreview")}\n"
            )
            .withSourceFile(
                "library/src/main/kotlin/com/example/multi/MultiPreviews.kt",
                "package com.example.multi\n\nannotation class PreviewLightDark\n\n" +
                    "annotation class PreviewScreenSizes\n\n${plainFunctions(11, "multi")}\n" +
                    "${previewFunctions(2, "multiPreview", "PreviewLightDark")}\n" +
                    "${previewFunctions(1, "sizesPreview", "PreviewScreenSizes")}\n"
            )
            .withSourceFile(
                "library/src/main/kotlin/com/example/custom/CustomPreviews.kt",
                "package com.example.custom\n\nannotation class DevicesPreview\n\n" +
                    "${plainFunctions(11, "custom")}\n${previewFunctions(1, "customPreview", "DevicesPreview")}\n"
            )
            .withSourceFile(
                "library/src/main/kotlin/com/example/over/OverPlain.kt",
                "package com.example.over\n\n${plainFunctions(12, "over")}\n"
            )
            .withSourceFile(
                "library/src/main/kotlin/com/example/helper/HelperWithoutPreview.kt",
                "package com.example.helper\n\nannotation class Preview\n\n" +
                    "${plainFunctions(11, "helper")}\nfun OrderSummaryPreviewSheet() = Unit\n" +
                    previewFunctions(4, "helperPreview") + "\n"
            )

        val result = build.runAndFail(":library:detektMain")

        assertTrue(
            result.output.contains("File 'OverPlain.kt' with '12' functions"),
            "twelve plain functions were not reported:\n${result.output}"
        )
        assertTrue(
            result.output.contains("File 'HelperWithoutPreview.kt' with '12' functions"),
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
            result.output.contains("File 'CustomPreviews.kt' with '12' functions"),
            "a project's own preview annotation was excluded without being listed:\n${result.output}"
        )
    }

    @Test
    fun GIVEN_previews_with_arguments_stacked_annotations_and_qualified_name_WHEN_detekt_runs_THEN_counts_none(
        @TempDir
        rootDirectory: File
    ) {
        val moduleScript = """
            plugins {
                id("org.jetbrains.kotlin.jvm")
                id("ru.astrainteractive.klibs.rules.gradle.detekt")
            }
        """.trimIndent()
        val build = IsolatedProjectsBuild(rootDirectory)
            .online()
            .withRootBuildScript("")
            .withModule(name = "library", buildScript = moduleScript)
            .withSourceFile(
                "library/src/main/kotlin/com/example/tooling/preview/Preview.kt",
                "package com.example.tooling.preview\n\nannotation class Preview(val showBackground: Boolean = false)\n"
            )
            .withSourceFile(
                "library/src/main/kotlin/com/example/stacked/StackedPreviews.kt",
                "package com.example.stacked\n\nimport com.example.tooling.preview.Preview\n\n" +
                    "annotation class Composable\n\n${plainFunctions(11, "stacked")}\n" +
                    "@Composable\n@Preview(showBackground = true)\nfun composableFirst() = Unit\n" +
                    "@Preview(showBackground = true)\n@Composable\nfun previewFirst() = Unit\n" +
                    "@com.example.tooling.preview.Preview\nfun qualified() = Unit\n"
            )
            .withSourceFile(
                "library/src/main/kotlin/com/example/over/OverPlain.kt",
                "package com.example.over\n\n${plainFunctions(12, "over")}\n"
            )

        val result = build.runAndFail(":library:detektMain")

        assertTrue(
            result.output.contains("File 'OverPlain.kt' with '12' functions"),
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
        val moduleScript = """
            plugins {
                id("org.jetbrains.kotlin.jvm")
                id("ru.astrainteractive.klibs.rules.gradle.detekt")
            }
        """.trimIndent()
        val build = IsolatedProjectsBuild(rootDirectory)
            .online()
            .withRootBuildScript("")
            .withModule(name = "library", buildScript = moduleScript)
            .withSourceFile(
                "config/detekt/detekt.yml",
                "complexity:\n  TooManyFunctions:\n    ignoreAnnotatedFunctions: [ 'Preview', 'DevicesPreview' ]\n"
            )
            .withSourceFile(
                "library/src/main/kotlin/com/example/custom/CustomPreviews.kt",
                "package com.example.custom\n\nannotation class DevicesPreview\n\n" +
                    "${plainFunctions(11, "custom")}\n${previewFunctions(2, "customPreview", "DevicesPreview")}\n"
            )
            .withSourceFile(
                "library/src/main/kotlin/com/example/over/OverPlain.kt",
                "package com.example.over\n\n${plainFunctions(12, "over")}\n"
            )

        val result = build.runAndFail(":library:detektMain")

        assertTrue(
            result.output.contains("File 'OverPlain.kt' with '12' functions"),
            "the project config did not keep the rule active:\n${result.output}"
        )
        assertTrue(
            !result.output.contains("File 'CustomPreviews.kt'"),
            "the listed project annotation was counted:\n${result.output}"
        )
    }
}
