@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.detekt.util

import dev.detekt.api.Config
import dev.detekt.core.config.YamlConfig
import org.junit.jupiter.api.Test
import java.io.StringReader
import kotlin.test.assertEquals

internal class ProjectSettingsTest {
    private fun ruleConfig(yaml: String): Config {
        return YamlConfig.load(StringReader(yaml)).subConfig("architecture").subConfig("Rule")
    }

    @Test
    fun GIVEN_project_settings_WHEN_read_from_a_rule_config_THEN_reaches_the_rule_set_of_the_root() {
        val yaml = """
            architecture:
              Rule:
                active: true
            style:
              MaxLineLength:
                maxLineLength: 77
            complexity:
              LongMethod:
                allowedLines: 12
        """.trimIndent()
        val config = ruleConfig(yaml)

        assertEquals(77, config.maxLineLength())
        assertEquals(
            12,
            config.projectIntSetting(group = "complexity", rule = "LongMethod", key = "allowedLines", default = 60)
        )
    }

    @Test
    fun GIVEN_no_project_settings_WHEN_read_THEN_returns_the_defaults() {
        val config = ruleConfig(
            """
                architecture:
                  Rule:
                    active: true
            """.trimIndent()
        )

        assertEquals(120, config.maxLineLength())
        assertEquals(
            60,
            config.projectIntSetting(group = "complexity", rule = "LongMethod", key = "allowedLines", default = 60)
        )
        assertEquals(120, Config.empty.maxLineLength())
    }
}
