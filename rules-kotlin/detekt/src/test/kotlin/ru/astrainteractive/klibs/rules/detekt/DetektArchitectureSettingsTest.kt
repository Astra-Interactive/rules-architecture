@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.detekt

import dev.detekt.api.Config
import dev.detekt.core.config.YamlConfig
import dev.detekt.rules.coroutines.GlobalCoroutineUsage
import dev.detekt.rules.naming.PackageNaming
import dev.detekt.rules.style.DataClassContainsFunctions
import dev.detekt.rules.style.DataClassShouldBeImmutable
import dev.detekt.rules.style.ForbiddenComment
import dev.detekt.rules.style.ForbiddenImport
import dev.detekt.rules.style.ForbiddenMethodCall
import dev.detekt.rules.style.MagicNumber
import dev.detekt.rules.style.WildcardImport
import dev.detekt.test.lint
import dev.detekt.test.lintWithContext
import dev.detekt.test.utils.createEnvironment
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

internal class DetektArchitectureSettingsTest {
    private val settings: Config = loadSettings()
    private val styleConfig: Config = settings.subConfig("style")

    private fun loadSettings(): Config {
        val stream = checkNotNull(javaClass.classLoader.getResourceAsStream("detekt-architecture.yml")) {
            "detekt-architecture.yml is missing from the rule set jar"
        }
        return YamlConfig.load(stream.reader())
    }

    @Test
    fun GIVEN_region_and_separator_comments_WHEN_linted_THEN_reports_each() {
        val code = """
            // region Helpers
            fun first() = Unit
            //endregion

            // #region legacy
            // ------------
            // === Helpers ===
            /* ======= */
            // <editor-fold desc="Helpers">
            fun second() = Unit
        """.trimIndent()

        val findings = ForbiddenComment(styleConfig.subConfig("ForbiddenComment")).lint(code)

        assertEquals(7, findings.size)
    }

    @Test
    fun GIVEN_ordinary_comments_mentioning_regions_WHEN_linted_THEN_reports_nothing() {
        val code = """
            // Regional prices are cached for a day.
            // region-specific taxes are applied by the caller
            // Retries a - b -- c until the region answers.
            /**
             * Returns the region of the player.
             */
            fun region(): String = ""
        """.trimIndent()

        val findings = ForbiddenComment(styleConfig.subConfig("ForbiddenComment")).lint(code)

        assertEquals(0, findings.size)
    }

    @Test
    fun GIVEN_todo_marker_WHEN_linted_THEN_shared_marker_is_still_reported() {
        val code = """
            // TODO: remove after the migration
            fun first() = Unit
        """.trimIndent()

        val findings = ForbiddenComment(styleConfig.subConfig("ForbiddenComment")).lint(code)

        assertEquals(1, findings.size)
    }

    @Test
    fun GIVEN_kotlinx_datetime_instant_WHEN_linted_THEN_reports_it_and_allows_kotlin_time() {
        val code = """
            import kotlinx.datetime.Instant
            import kotlin.time.Duration
        """.trimIndent()

        val findings = ForbiddenImport(styleConfig.subConfig("ForbiddenImport")).lint(code)

        assertEquals(1, findings.size)
    }

    @Test
    fun GIVEN_qualified_or_aliased_resource_calls_WHEN_typed_lint_runs_THEN_requires_wrappers() {
        val resources = """
            package org.jetbrains.compose.resources

            fun painterResource(id: Int): Int = id
            fun stringResource(id: Int): String = id.toString()
        """.trimIndent()
        val code = """
            package x.offer.composable

            import org.jetbrains.compose.resources.stringResource as text

            fun painterResource(id: Int): Int = id

            fun read() {
                org.jetbrains.compose.resources.painterResource(1)
                text(2)
                painterResource(3)
            }
        """.trimIndent()
        val findings = ForbiddenMethodCall(styleConfig.subConfig("ForbiddenMethodCall/resource")).lintWithContext(
            createEnvironment(),
            code,
            resources
        )

        assertEquals(2, findings.size)
    }

    @Test
    fun GIVEN_compose_values_in_vals_and_inline_WHEN_linted_THEN_reports_only_the_bare_number() {
        val code = """
            private val PreviewCanvasColor = Color(0xFF1F1F1F)
            private val CardTopSpacing = 64.dp

            fun computeShift(offset: Int): Int = offset * 37
        """.trimIndent()

        val findings = MagicNumber(styleConfig.subConfig("MagicNumber")).lint(code)

        assertEquals(1, findings.size)
    }

    @Test
    fun GIVEN_callback_thread_and_di_framework_imports_WHEN_linted_THEN_reports_only_callback_and_thread_imports() {
        val code = """
            import android.os.Handler
            import dagger.Module
            import dev.zacsweers.metro.Inject
            import java.util.Timer
            import java.util.TimerTask
            import javax.inject.Inject
            import kotlin.concurrent.thread
            import kotlin.coroutines.suspendCoroutine
            import kotlinx.coroutines.channels.trySendBlocking
            import kotlinx.coroutines.suspendCancellableCoroutine
            import org.koin.core.module.Module
        """.trimIndent()

        val findings = ForbiddenImport(styleConfig.subConfig("ForbiddenImport")).lint(code)

        assertEquals(6, findings.size)
    }

    @Test
    fun GIVEN_executor_and_future_imports_WHEN_linted_THEN_reports_each_outside_their_boundary() {
        val code = """
            import java.util.concurrent.CompletableFuture
            import java.util.concurrent.Executor
            import java.util.concurrent.Executors
        """.trimIndent()

        val executors = ForbiddenImport(styleConfig.subConfig("ForbiddenImport/executor")).lint(code)
        val futures = ForbiddenImport(styleConfig.subConfig("ForbiddenImport/future")).lint(code)

        assertEquals(2, executors.size)
        assertEquals(1, futures.size)
    }

    @Test
    fun GIVEN_resource_reads_WHEN_linted_with_resource_settings_THEN_reports_each_outside_util() {
        val code = """
            import androidx.compose.ui.res.painterResource
            import androidx.compose.ui.res.stringResource
            import org.jetbrains.compose.resources.painterResource
            import org.jetbrains.compose.resources.stringResource
            import org.jetbrains.compose.resources.vectorResource
        """.trimIndent()
        val resourceConfig = styleConfig.subConfig("ForbiddenImport/resource")

        val findings = ForbiddenImport(resourceConfig).lint(code)

        assertEquals(4, findings.size)
        assertEquals(listOf("**/util/**"), resourceConfig.valueOrNull<List<String>>("excludes"))
    }

    @Test
    fun GIVEN_bukkit_scheduler_and_attachment_imports_WHEN_linted_THEN_reports_each() {
        val code = """
            import kotlinx.coroutines.launch
            import org.bukkit.event.Listener
            import org.bukkit.permissions.Permission
            import org.bukkit.permissions.PermissionAttachment
            import org.bukkit.scheduler.BukkitRunnable
            import org.bukkit.scheduler.BukkitScheduler
            import org.bukkit.scheduler.BukkitTask
        """.trimIndent()

        val findings = ForbiddenImport(styleConfig.subConfig("ForbiddenImport/bukkit")).lint(code)

        assertEquals(4, findings.size)
    }

    @Test
    fun GIVEN_bukkit_scheduler_calls_WHEN_typed_lint_runs_THEN_reports_each_method() {
        val code = """
            import org.bukkit.Server
            import org.bukkit.plugin.Plugin

            fun schedule(server: Server, plugin: Plugin, task: Runnable) {
                server.scheduler.runTask(plugin, task)
                server.scheduler.runTaskAsynchronously(plugin, task)
                server.scheduler.runTaskLater(plugin, task, 20L)
                server.scheduler.runTaskLaterAsynchronously(plugin, task, 20L)
                server.scheduler.runTaskTimer(plugin, task, 20L, 20L)
                server.scheduler.runTaskTimerAsynchronously(plugin, task, 20L, 20L)
                server.scheduler.scheduleSyncDelayedTask(plugin, task, 20L)
                server.scheduler.scheduleSyncRepeatingTask(plugin, task, 20L, 20L)
                server.scheduler.scheduleAsyncDelayedTask(plugin, task, 20L)
                server.scheduler.scheduleAsyncRepeatingTask(plugin, task, 20L, 20L)
                server.scheduler.callSyncMethod(plugin, task)
            }
        """.trimIndent()

        val findings = ForbiddenMethodCall(styleConfig.subConfig("ForbiddenMethodCall/bukkit")).lintWithContext(
            createEnvironment(),
            code,
            *BUKKIT_STUBS.toTypedArray()
        )

        assertEquals(11, findings.size)
    }

    @Test
    fun GIVEN_attachment_on_a_player_and_scheduler_reference_WHEN_typed_lint_runs_THEN_reports_both() {
        val code = """
            import org.bukkit.Server
            import org.bukkit.entity.Player
            import org.bukkit.plugin.Plugin

            fun attach(player: Player, plugin: Plugin, server: Server) {
                player.addAttachment(plugin)
                val schedule = server.scheduler::callSyncMethod
            }
        """.trimIndent()

        val findings = ForbiddenMethodCall(styleConfig.subConfig("ForbiddenMethodCall/bukkit")).lintWithContext(
            createEnvironment(),
            code,
            *BUKKIT_STUBS.toTypedArray()
        )

        assertEquals(2, findings.size)
    }

    @Test
    fun GIVEN_coroutine_code_and_a_namesake_WHEN_typed_lint_runs_THEN_reports_nothing() {
        val code = """
            import kotlinx.coroutines.CoroutineDispatcher
            import kotlinx.coroutines.delay
            import kotlinx.coroutines.withContext
            import org.bukkit.entity.Player

            class ScheduledJob {
                fun runTask() = Unit
            }

            suspend fun check(dispatcher: CoroutineDispatcher, player: Player) {
                withContext(dispatcher) { delay(1L) }
                ScheduledJob().runTask()
                player.hasPermission("x")
            }
        """.trimIndent()

        val findings = ForbiddenMethodCall(styleConfig.subConfig("ForbiddenMethodCall/bukkit")).lintWithContext(
            createEnvironment(),
            code,
            *(BUKKIT_STUBS + COROUTINES_STUB).toTypedArray()
        )

        assertEquals(0, findings.size)
    }

    @Test
    fun GIVEN_coroutine_settings_WHEN_read_THEN_finally_rule_is_active_and_swallowed_one_is_replaced() {
        val coroutines = settings.subConfig("coroutines")

        assertEquals(
            listOf(true, false),
            listOf("SuspendFunInFinallySection", "SuspendFunSwallowedCancellation")
                .map { rule -> coroutines.subConfig(rule).valueOrDefault("active", false) }
        )
    }

    @Test
    fun GIVEN_java_util_wildcard_WHEN_linted_THEN_reports_it() {
        val code = """
            import java.util.*
            import kotlin.time.Duration
        """.trimIndent()

        val findings = WildcardImport(styleConfig.subConfig("WildcardImport")).lint(code)

        assertEquals(1, findings.size)
    }

    @Test
    fun GIVEN_data_class_with_a_conversion_and_a_var_WHEN_linted_THEN_reports_both() {
        val code = """
            data class Plan(var price: Int) {
                fun toContent(): String = price.toString()
            }
        """.trimIndent()

        val functions = DataClassContainsFunctions(styleConfig.subConfig("DataClassContainsFunctions")).lint(code)
        val mutable = DataClassShouldBeImmutable(styleConfig.subConfig("DataClassShouldBeImmutable")).lint(code)

        assertEquals(2, functions.size + mutable.size)
    }

    @Test
    fun GIVEN_global_scope_WHEN_linted_THEN_reports_it() {
        val code = """
            import kotlinx.coroutines.GlobalScope
            import kotlinx.coroutines.launch

            fun start() {
                GlobalScope.launch { }
            }
        """.trimIndent()

        val findings = GlobalCoroutineUsage(settings.subConfig("coroutines").subConfig("GlobalCoroutineUsage"))
            .lint(code)

        assertEquals(1, findings.size)
    }

    @Test
    fun GIVEN_package_with_an_upper_case_letter_WHEN_linted_THEN_reports_it_and_allows_lowercase() {
        val rule = PackageNaming(settings.subConfig("naming").subConfig("PackageNaming"))

        assertEquals(1, rule.lint("package com.example.featureFlag").size)
        assertEquals(0, rule.lint("package com.example.featureflag2").size)
    }

    @Test
    fun GIVEN_old_time_imports_WHEN_linted_THEN_reports_each() {
        val code = """
            import java.util.Date
            import kotlinx.datetime.Clock
            import kotlin.time.Clock
        """.trimIndent()

        val findings = ForbiddenImport(styleConfig.subConfig("ForbiddenImport")).lint(code)

        assertEquals(2, findings.size)
    }

    @Test
    fun GIVEN_java_time_imports_WHEN_linted_with_time_settings_THEN_reports_each() {
        val code = """
            import java.time.Duration
            import java.time.Instant
            import java.time.LocalDateTime
            import java.util.Calendar
            import kotlin.time.Duration
        """.trimIndent()

        val findings = ForbiddenImport(styleConfig.subConfig("ForbiddenImport/time")).lint(code)

        assertEquals(4, findings.size)
    }

    private companion object {
        val BUKKIT_STUBS: List<String> = listOf(
            """
                package org.bukkit

                import org.bukkit.scheduler.BukkitScheduler

                interface Server {
                    val scheduler: BukkitScheduler
                }
            """.trimIndent(),
            """
                package org.bukkit.plugin

                interface Plugin
            """.trimIndent(),
            """
                package org.bukkit.permissions

                import org.bukkit.plugin.Plugin

                interface Permissible {
                    fun addAttachment(plugin: Plugin): PermissionAttachment
                    fun hasPermission(name: String): Boolean
                }

                class PermissionAttachment
            """.trimIndent(),
            """
                package org.bukkit.entity

                import org.bukkit.permissions.Permissible

                interface Player : Permissible
            """.trimIndent(),
            """
                package org.bukkit.scheduler

                import org.bukkit.plugin.Plugin

                interface BukkitScheduler {
                    fun runTask(plugin: Plugin, task: Runnable)
                    fun runTaskAsynchronously(plugin: Plugin, task: Runnable)
                    fun runTaskLater(plugin: Plugin, task: Runnable, delay: Long)
                    fun runTaskLaterAsynchronously(plugin: Plugin, task: Runnable, delay: Long)
                    fun runTaskTimer(plugin: Plugin, task: Runnable, delay: Long, period: Long)
                    fun runTaskTimerAsynchronously(plugin: Plugin, task: Runnable, delay: Long, period: Long)
                    fun scheduleSyncDelayedTask(plugin: Plugin, task: Runnable, delay: Long): Int
                    fun scheduleSyncRepeatingTask(plugin: Plugin, task: Runnable, delay: Long, period: Long): Int
                    fun scheduleAsyncDelayedTask(plugin: Plugin, task: Runnable, delay: Long): Int
                    fun scheduleAsyncRepeatingTask(plugin: Plugin, task: Runnable, delay: Long, period: Long): Int
                    fun callSyncMethod(plugin: Plugin, task: Runnable)
                }
            """.trimIndent(),
        )

        val COROUTINES_STUB: String = """
            package kotlinx.coroutines

            interface CoroutineDispatcher

            suspend fun <T> withContext(dispatcher: CoroutineDispatcher, block: suspend () -> T): T = block()

            suspend fun delay(timeMillis: Long) = Unit
        """.trimIndent()
    }
}
