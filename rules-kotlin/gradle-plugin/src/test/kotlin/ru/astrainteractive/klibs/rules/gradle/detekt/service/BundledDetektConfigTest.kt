@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.gradle.detekt.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class BundledDetektConfigTest {
    private fun readPackagePattern(): Regex {
        val resource = checkNotNull(javaClass.getResource(BUNDLED_CONFIG)) { "$BUNDLED_CONFIG is not bundled" }
        val section = resource.readText()
            .substringAfter("  PackageNaming:\n")
            .substringBefore("\n  TopLevelPropertyNaming:")
        val pattern = section.lines()
            .first { line -> line.trim().startsWith("packagePattern:") }
            .substringAfter("packagePattern:")
            .trim()
            .removeSurrounding("'")
        return Regex(pattern)
    }

    @Test
    fun GIVEN_bundled_config_WHEN_package_naming_matches_THEN_accepts_only_lowercase_segments() {
        val pattern = readPackagePattern()

        assertEquals(
            listOf(true, true, true, false, false, false),
            listOf(
                "com.example.featureflag2",
                "com.example.feature2.model",
                "app",
                "com.example.featureFlag",
                "com.example.Feature",
                "com.example.2feature"
            ).map(pattern::matches)
        )
    }

    private companion object {
        const val BUNDLED_CONFIG = "/ru/astrainteractive/klibs/rules/detekt.yml"
    }
}
