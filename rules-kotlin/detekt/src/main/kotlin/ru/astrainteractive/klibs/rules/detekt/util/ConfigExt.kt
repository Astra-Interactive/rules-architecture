package ru.astrainteractive.klibs.rules.detekt.util

import dev.detekt.api.Config
import ru.astrainteractive.klibs.rules.core.unit.model.UnitContext
import ru.astrainteractive.klibs.rules.core.unit.util.toUnitContext
import java.io.File

private const val DEFAULT_MAX_LINE = 120

internal fun Config.unitContextOrNull(): UnitContext? {
    val contextPath = valueOrNull<String>("unitContextFile").orEmpty()
    if (contextPath.isNotEmpty()) return File(contextPath).readText().toUnitContext()
    val encoded = valueOrNull<String>("unitContext")?.takeIf(String::isNotEmpty) ?: return null
    return encoded.toUnitContext()
}

internal fun Config.projectTechnologyWords(additional: List<String>): List<String> {
    return unitContextOrNull()?.technologyWords.orEmpty().plus(additional).distinct()
}

/**
 * An integer setting of a detekt rule of the project, read from the config root that holds this rule's set:
 * `<group>: <rule>: <key>`. The default applies when the project sets none.
 */
internal fun Config.projectIntSetting(group: String, rule: String, key: String, default: Int): Int {
    val projectConfig = parent?.parent ?: return default
    return projectConfig.subConfig(group).subConfig(rule).valueOrDefault(key, default)
}

/**
 * The project's detekt `MaxLineLength`, 120 when it sets none.
 */
internal fun Config.maxLineLength(): Int {
    return projectIntSetting(
        group = "style",
        rule = "MaxLineLength",
        key = "maxLineLength",
        default = DEFAULT_MAX_LINE
    )
}
