package ru.astrainteractive.klibs.rules.gradle.linter.extension.model

import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.core.unit.model.UnitRole
import ru.astrainteractive.klibs.rules.core.unit.util.toAllowedDependencies
import ru.astrainteractive.klibs.rules.core.unit.util.toDisabledRules

public abstract class LinterExtension {
    internal var configuredUnitKind: UnitKind? = null
        private set

    internal var configuredPlatform: Boolean = false
        private set

    internal var configuredHost: Boolean = false
        private set

    internal var configuredDisabledRules: Map<String, String> = emptyMap()
        private set

    internal var configuredAllowedDependencies: Map<String, String> = emptyMap()
        private set

    public abstract val rootPackage: Property<String>

    public abstract val entryPointWords: SetProperty<String>

    public abstract val technologyWords: SetProperty<String>

    public abstract val extensionKinds: SetProperty<String>

    public abstract val roleKinds: SetProperty<String>

    public fun unit(value: UnitRole) {
        val disabled = value.checks.toDisabledRules()
        val allowed = value.checks.toAllowedDependencies()
        if (configuredUnitKind != null) {
            require(configuredUnitKind == value.kind) {
                "Conflicting linter unit roles: $configuredUnitKind and ${value.kind}"
            }
            val sameFlags = configuredPlatform == value.platform && configuredHost == value.host
            val sameChecks = configuredDisabledRules == disabled && configuredAllowedDependencies == allowed
            require(sameFlags && sameChecks) {
                "Conflicting linter.unit settings for ${value.kind}"
            }
        }
        configuredUnitKind = value.kind
        configuredPlatform = value.platform
        configuredHost = value.host
        configuredDisabledRules = disabled
        configuredAllowedDependencies = allowed
    }
}
