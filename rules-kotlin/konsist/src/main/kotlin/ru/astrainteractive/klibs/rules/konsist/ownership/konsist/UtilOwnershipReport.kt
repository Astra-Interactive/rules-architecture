package ru.astrainteractive.klibs.rules.konsist.ownership.konsist

import ru.astrainteractive.klibs.rules.konsist.ownership.model.OwnershipAssessment.Status
import ru.astrainteractive.klibs.rules.konsist.ownership.model.OwnershipDeclaration
import ru.astrainteractive.klibs.rules.konsist.ownership.model.OwnershipSite

/**
 * The advisory section for `util`: of every function and extension property of a `util` package, who uses it in
 * production. A use through another `util` declaration counts as the use of that declaration's users; tests,
 * `testFixtures` and `di` wiring are not users. The `expect` declaration and its `actual` ones are one member, not
 * overloads.
 */
internal class UtilOwnershipReport {
    private fun findReferrers(
        name: String,
        sites: List<OwnershipSite>,
        visited: MutableSet<String>
    ): List<OwnershipSite> {
        if (!visited.add(name)) return emptyList()
        val direct = sites.filter { site -> name in site.declaration.references && !site.declaration.wiring }
        val indirect = direct.filter(OwnershipSite::inUtil).flatMap { site ->
            findReferrers(
                site.declaration.name,
                sites,
                visited
            )
        }
        return (direct + indirect).distinct()
    }

    private fun describe(status: Status, users: List<OwnershipSite>): String {
        val files = users.map(OwnershipSite::file).distinct().sorted()
        return when (status) {
            Status.EXTERNAL ->
                "public declaration of a published library; external users are not visible in this build"
            Status.UNCERTAIN ->
                "overloads, an ambiguous name or an operator, infix or delegate form; " +
                    "inspect before deciding placement"
            Status.UNKNOWN -> "no production user found; this does not prove unused code"
            Status.CANDIDATE -> {
                val subject = users.map(OwnershipSite::holder).distinct().singleOrNull() ?: files.single()
                "only $subject uses it — check: a step of that class → its private member; " +
                    "a general operation → stays in util (arch-package.md, Files)"
            }
            Status.RETAIN -> "${files.size} files use it (${files.joinToString()})"
        }
    }

    private fun isOverloaded(group: List<OwnershipSite>): Boolean {
        return group.filterNot(OwnershipSite::actual).ifEmpty { group }.size > 1
    }

    private fun StringBuilder.appendMember(group: List<OwnershipSite>, sites: List<OwnershipSite>) {
        val member = group.first()
        val name = member.declaration.name
        val referrers = findReferrers(
            name,
            sites,
            mutableSetOf()
        )
        val chain = referrers.filter(OwnershipSite::inUtil).map { site -> site.declaration.name } + name
        val isAmbiguous = referrers.any { site ->
            site.declaration.ambiguousReferences.any { reference -> reference in chain }
        }
        val users = referrers.filterNot(OwnershipSite::inUtil)
        val files = users.map(OwnershipSite::file).distinct().sorted()
        val isExternal = member.publicApi && member.declaration.unit.context.publishedLibrary
        val status = when {
            isExternal -> Status.EXTERNAL
            isOverloaded(group) || member.unusualForm || isAmbiguous -> Status.UNCERTAIN
            users.isEmpty() -> Status.UNKNOWN
            files.size == 1 -> Status.CANDIDATE
            else -> Status.RETAIN
        }
        appendLine("UTIL $status $name: ${describe(status, users)}")
        appendLine("  declared: ${group.map { site -> site.declaration.location }.sorted().joinToString()}")
        users.map(OwnershipSite::declaration).sortedBy(OwnershipDeclaration::location).forEach { user ->
            appendLine("  USER ${user.unit.path} ${user.location} (${user.name})")
        }
    }

    fun render(sites: List<OwnershipSite>): String {
        val members = sites.filter(OwnershipSite::listed).groupBy { site -> site.declaration.name }.toSortedMap()
        if (members.isEmpty()) return ""
        return buildString {
            appendLine()
            appendLine("UTIL OWNERSHIP — advisory, not architecture violations; nothing is moved.")
            appendLine(
                "Users are production sources only: tests, testFixtures and di wiring do not count."
            )
            appendLine("Lexical evidence, as above: check a candidate before moving anything.")
            members.values.forEach { group ->
                appendMember(
                    group,
                    sites
                )
            }
        }
    }
}
