package ru.astrainteractive.klibs.rules.core.unit.model

/** Role configuration before it is normalized into a transportable [UnitContext]. */
public sealed class UnitRole(
    public val kind: UnitKind,
    public val platform: Boolean = false,
    public val host: Boolean = false,
    public val checks: Checks = Checks()
) {
    public class EntryPoint(checks: Checks = Checks()) : UnitRole(UnitKind.ENTRY_POINT, checks = checks)

    public class Api(checks: Checks = Checks()) : UnitRole(UnitKind.API, checks = checks)

    /** Matches the stable `IMPL` role tag in the public configuration API. */
    @Suppress("ImplementationName")
    public class Impl(
        platform: Boolean = false,
        checks: Checks = Checks()
    ) : UnitRole(UnitKind.IMPL, platform = platform, checks = checks)

    public class Technology(checks: Checks = Checks()) : UnitRole(UnitKind.TECHNOLOGY, checks = checks)

    public class Ui(
        host: Boolean = false,
        checks: Checks = Checks()
    ) : UnitRole(UnitKind.UI, host = host, checks = checks)

    public class Core(
        platform: Boolean = false,
        checks: Checks = Checks()
    ) : UnitRole(UnitKind.CORE, platform = platform, checks = checks)

    public class Fake(checks: Checks = Checks()) : UnitRole(UnitKind.FAKE, checks = checks)
}
