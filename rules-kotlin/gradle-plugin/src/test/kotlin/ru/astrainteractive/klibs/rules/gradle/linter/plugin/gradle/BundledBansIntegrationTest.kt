@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.gradle.linter.plugin.gradle

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.astrainteractive.klibs.rules.gradle.fixture.IsolatedProjectsBuild
import java.io.File

class BundledBansIntegrationTest {
    @Test
    fun GIVEN_bundled_bukkit_bans_and_a_project_ban_WHEN_source_set_detekt_runs_THEN_reports_all_but_the_exempted_place(
        @TempDir
        rootDirectory: File
    ) {
        val build = IsolatedProjectsBuild(rootDirectory)
            .online()
            .withRootBuildScript("")
            .withModule(name = "bukkit", buildScript = BUKKIT_SCRIPT)
            .withModule(name = "modules:library", buildScript = LIBRARY_SCRIPT)
            .withSourceFile("config/detekt/detekt.yml", PROJECT_CONFIG)
        BUKKIT_SOURCES.plus(LIBRARY_SOURCES).forEach { (path, content) -> build.withSourceFile(path, content) }

        val output = build.runAndFail(":modules:library:detektMain").output

        val banFindings = BAN_FINDING.findAll(output)
            .map { match -> match.groupValues[1] + " " + match.groupValues[2] }
            .sorted()
            .toList()
        assertEquals(
            listOf(
                "BareSuppress.kt ForbiddenImport/bukkit",
                "BareSuppress.kt ForbiddenMethodCall/bukkit",
                "PlainScheduler.kt ForbiddenMethodCall/bukkit",
                "PlainScheduler.kt ForbiddenMethodCall/bukkit",
                "ProjectBan.kt ForbiddenImport",
                "ProjectBan.kt ForbiddenImport/project"
            ),
            banFindings,
            output
        )
    }

    private companion object {
        val BAN_FINDING = Regex("""(\w+\.kt):\d+:\d+ .*\[(Forbidden(?:Import|MethodCall)(?:/\w+)?)]""")

        val BUKKIT_SOURCES = mapOf(
            "bukkit/src/main/java/org/bukkit/Server.java" to """
                package org.bukkit;

                import org.bukkit.scheduler.BukkitScheduler;

                public interface Server {
                    BukkitScheduler getScheduler();
                }
            """.trimIndent(),
            "bukkit/src/main/java/org/bukkit/plugin/Plugin.java" to """
                package org.bukkit.plugin;

                import org.bukkit.Server;

                public interface Plugin {
                    Server getServer();
                }
            """.trimIndent(),
            "bukkit/src/main/java/org/bukkit/scheduler/BukkitTask.java" to """
                package org.bukkit.scheduler;

                public interface BukkitTask {
                }
            """.trimIndent(),
            "bukkit/src/main/java/org/bukkit/scheduler/BukkitScheduler.java" to """
                package org.bukkit.scheduler;

                import org.bukkit.plugin.Plugin;

                public interface BukkitScheduler {
                    BukkitTask runTask(Plugin plugin, Runnable task);
                }
            """.trimIndent(),
            "bukkit/src/main/java/org/bukkit/permissions/Permissible.java" to """
                package org.bukkit.permissions;

                import org.bukkit.plugin.Plugin;

                public interface Permissible {
                    PermissionAttachment addAttachment(Plugin plugin);
                }
            """.trimIndent(),
            "bukkit/src/main/java/org/bukkit/permissions/PermissionAttachment.java" to """
                package org.bukkit.permissions;

                public class PermissionAttachment {
                }
            """.trimIndent(),
            "bukkit/src/main/java/org/bukkit/entity/Player.java" to """
                package org.bukkit.entity;

                import org.bukkit.permissions.Permissible;

                public interface Player extends Permissible {
                }
            """.trimIndent()
        )

        val LIBRARY_SOURCES = mapOf(
            "modules/library/src/main/kotlin/com/example/library/scheduler/PlainScheduler.kt" to """
                package com.example.library.scheduler

                import org.bukkit.entity.Player
                import org.bukkit.plugin.Plugin

                fun schedulePlain(plugin: Plugin, player: Player) {
                    plugin.server.scheduler.runTask(plugin) { }
                    player.addAttachment(plugin)
                }
            """.trimIndent(),
            "modules/library/src/main/kotlin/com/example/library/project/ProjectBan.kt" to """
                package com.example.library.project

                import java.util.BitSet
                import java.util.Timer

                fun projectBits(): BitSet = BitSet()

                fun projectTimer(): Timer = Timer()
            """.trimIndent(),
            "modules/library/src/main/kotlin/com/example/library/exempt/ExemptScheduler.kt" to """
                @file:Suppress("ForbiddenImport/bukkit")

                package com.example.library.exempt

                import org.bukkit.plugin.Plugin
                import org.bukkit.scheduler.BukkitTask

                @Suppress("ForbiddenMethodCall/bukkit")
                fun startExempt(plugin: Plugin): BukkitTask = plugin.server.scheduler.runTask(plugin) { }
            """.trimIndent(),
            "modules/library/src/main/kotlin/com/example/library/bare/BareSuppress.kt" to """
                @file:Suppress("ForbiddenImport")

                package com.example.library.bare

                import org.bukkit.plugin.Plugin
                import org.bukkit.scheduler.BukkitTask

                @Suppress("ForbiddenMethodCall")
                fun startBare(plugin: Plugin): BukkitTask = plugin.server.scheduler.runTask(plugin) { }
            """.trimIndent()
        )

        val BUKKIT_SCRIPT = """
            plugins {
                `java-library`
            }
        """.trimIndent()

        val LIBRARY_SCRIPT = """
            plugins {
                id("org.jetbrains.kotlin.jvm")
                id("ru.astrainteractive.klibs.rules.gradle.linter")
            }

            dependencies {
                implementation(project(":bukkit"))
            }
        """.trimIndent()

        val PROJECT_CONFIG = """
            style:
              ForbiddenImport/project:
                active: true
                forbiddenImports:
                  - value: 'java.util.BitSet'
                    reason: 'Use a Set of Int.'
        """.trimIndent()
    }
}
