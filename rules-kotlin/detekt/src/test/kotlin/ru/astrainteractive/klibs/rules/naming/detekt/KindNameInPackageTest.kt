@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.naming.detekt

import dev.detekt.api.Config
import dev.detekt.core.config.YamlConfig
import dev.detekt.test.lintWithContext
import dev.detekt.test.utils.createEnvironment
import org.junit.jupiter.api.Test
import ru.astrainteractive.klibs.rules.core.unit.model.ProductKind
import ru.astrainteractive.klibs.rules.core.unit.model.UnitContext
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import ru.astrainteractive.klibs.rules.core.unit.util.encode
import java.io.StringReader
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class KindNameInPackageTest {
    private val rule = KindNameInPackage(Config.empty)
    private val environment = createEnvironment()

    @Test
    fun GIVEN_service_word_in_type_name_WHEN_linted_THEN_reports_it_without_a_platform_role() {
        val code = """
            package ru.astrainteractive.aspekt.module.jail

            class JailService
            data class ServiceCategoryItem(val name: String)
            class JailServices
            object ServicesPreviewFixture
            class Serviceable
        """.trimIndent()

        val findings = rule.lintWithContext(environment, code)

        assertEquals(
            listOf(
                "JailService",
                "ServiceCategoryItem",
                "JailServices"
            ),
            findings.map { finding -> finding.message.substringAfter("from '").substringBefore("'") }
        )
        assertEquals(
            "Remove the word Service from 'JailService': a pure rule is a util function and a capability a " +
                "technology provides is a contract named for its role; only a component the platform runs on its " +
                "own lifecycle is named Service, and it lives in a service package (arch-domain.md, Domain service).",
            findings.first().message
        )
    }

    @Test
    fun GIVEN_service_word_in_entry_point_unit_WHEN_linted_THEN_still_reports_it() {
        val context = UnitContext(
            UnitKind.ENTRY_POINT,
            ProductKind.APP,
            false,
            emptySet(),
            emptyList()
        )
        val config = YamlConfig.load(StringReader("unitContext: '${context.encode()}'"))
        val code = "package example.worker\nclass SyncService\nclass PlainService : Runnable"

        assertEquals(2, KindNameInPackage(config).lintWithContext(environment, code).size)
    }

    @Test
    fun GIVEN_entry_point_root_subclassing_a_platform_service_WHEN_linted_THEN_reports_no_word_finding() {
        val context = UnitContext(
            UnitKind.ENTRY_POINT,
            ProductKind.APP,
            false,
            emptySet(),
            emptyList()
        )
        val config = YamlConfig.load(StringReader("unitContext: '${context.encode()}'"))
        val code = """
            package example.worker

            class SyncService : Service()
            class WatchService : LifecycleService()
            class QualifiedService : android.app.Service()
        """.trimIndent()

        assertEquals(0, KindNameInPackage(config).lintWithContext(environment, code).size)
    }

    @Test
    fun GIVEN_platform_service_with_service_word_WHEN_linted_THEN_reports_one_finding() {
        val code = "package example.worker\nclass SyncService : android.app.Service()"
        val platform = "package android.app\nopen class Service"

        val messages = rule.lintWithContext(
            environment,
            code,
            platform
        ).map { finding -> finding.message }

        assertEquals(1, messages.size)
        assertTrue(messages.single().contains("subtype of android.app.Service"))
    }

    @Test
    fun GIVEN_service_name_inside_service_package_WHEN_linted_THEN_reports_nothing() {
        val code = """
            package ru.astrainteractive.aspekt.module.jail.service

            class UnJailService
        """.trimIndent()

        assertEquals(0, rule.lintWithContext(environment, code).size)
    }

    @Test
    fun GIVEN_resolved_platform_service_hierarchy_WHEN_linted_THEN_reports_role_even_without_service_in_name() {
        val code = """
            package example.worker

            import android.app.Service as AndroidWorker

            interface StatusSource
            open class BaseWorker : AndroidWorker()
            class SyncWorker : BaseWorker(), StatusSource
        """.trimIndent()
        val platform = "package android.app\nopen class Service"

        val messages = rule.lintWithContext(
            environment,
            code,
            platform
        ).map { finding -> finding.message }

        assertEquals(2, messages.size)
        assertTrue(messages.all { message -> message.contains("subtype of android.app.Service") })
        assertTrue(messages.all { message -> message.contains("known types and annotations only") })
    }

    @Test
    fun GIVEN_framework_annotation_and_custom_service_types_WHEN_configured_THEN_recognizes_them() {
        val code = """
            package example.worker

            import com.intellij.openapi.components.Service as PlatformComponent
            import custom.Managed

            @PlatformComponent
            class PreviewOwner
            @Managed
            class CustomWorker
            class CustomTimer : custom.Timer()
        """.trimIndent()
        val platform = "package com.intellij.openapi.components\nannotation class Service"
        val custom = "package custom\nannotation class Managed\nopen class Timer"
        val settings = "serviceBaseTypes: [ custom.Timer ]\nserviceAnnotations: [ custom.Managed ]"
        val configured = KindNameInPackage(YamlConfig.load(StringReader(settings)))

        assertEquals(
            1,
            rule.lintWithContext(
                environment,
                code,
                platform,
                custom
            ).size
        )
        assertEquals(
            3,
            configured.lintWithContext(
                environment,
                code,
                platform,
                custom
            ).size
        )
    }

    @Test
    fun GIVEN_recognized_service_in_service_package_WHEN_linted_THEN_reports_nothing() {
        val code = "package example.service\nclass Worker : android.app.Service()"
        val platform = "package android.app\nopen class Service"

        assertEquals(
            0,
            rule.lintWithContext(
                environment,
                code,
                platform
            ).size
        )
    }

    @Test
    fun GIVEN_platform_service_in_entry_point_WHEN_linted_THEN_reports_nothing() {
        val context = UnitContext(
            UnitKind.ENTRY_POINT,
            ProductKind.APP,
            false,
            emptySet(),
            emptyList()
        )
        val config = YamlConfig.load(StringReader("unitContext: '${context.encode()}'"))
        val code = "package example.worker\nclass Worker : android.app.Service()"
        val platform = "package android.app\nopen class Service"
        val findings = KindNameInPackage(config).lintWithContext(
            environment,
            code,
            platform
        )

        assertEquals(0, findings.size)
    }

    @Test
    fun GIVEN_model_and_entity_suffix_in_domain_model_WHEN_linted_THEN_reports_each() {
        val code = """
            package ru.astrainteractive.aspekt.module.jail.model

            data class JailModel(val name: String)

            data class JailEntity(val name: String)
        """.trimIndent()

        assertEquals(2, rule.lintWithContext(environment, code).size)
    }

    @Test
    fun GIVEN_entity_suffix_in_technology_model_WHEN_linted_THEN_reports_nothing() {
        val code = """
            package ru.astrainteractive.aspekt.module.jail.data.exposed.model

            class JailEntity
        """.trimIndent()

        assertEquals(0, rule.lintWithContext(environment, code).size)
    }

    @Test
    fun GIVEN_entity_suffix_in_model_below_room_WHEN_linted_THEN_reports_nothing() {
        val code = """
            package ru.astrainteractive.bsb.data.room.dictionary.model

            class DictionaryEntity
        """.trimIndent()

        assertEquals(0, rule.lintWithContext(environment, code).size)
    }

    @Test
    fun GIVEN_model_suffix_in_model_below_data_without_technology_WHEN_linted_THEN_reports_it() {
        val code = """
            package ru.astrainteractive.astrarating.data.dao.rating.model

            data class RatingModel(val value: Int)
        """.trimIndent()

        assertEquals(1, rule.lintWithContext(environment, code).size)
    }

    @Test
    fun GIVEN_model_package_above_data_WHEN_linted_THEN_reports_suffix() {
        val code = """
            package ru.astrainteractive.aspekt.module.jail.model.data

            class JailModel
        """.trimIndent()

        assertEquals(1, rule.lintWithContext(environment, code).size)
    }

    @Test
    fun GIVEN_suffix_outside_model_package_WHEN_linted_THEN_reports_nothing() {
        val code = """
            package ru.astrainteractive.aspekt.module.jail.viewmodel

            class JailViewModel

            val anonymous = object {}
        """.trimIndent()

        assertEquals(0, rule.lintWithContext(environment, code).size)
    }

    @Test
    fun GIVEN_helper_util_and_manager_classes_WHEN_linted_THEN_reports_each() {
        val code = """
            package ru.astrainteractive.astrarating.core.util

            class RatingHelper

            object StringUtils

            class CacheManager

            class Utility
        """.trimIndent()

        assertEquals(3, rule.lintWithContext(environment, code).size)
    }

    @Test
    fun GIVEN_controller_suffix_in_type_name_WHEN_linted_THEN_reports_only_the_suffix() {
        val code = """
            package ru.astrainteractive.astrarating.core.util

            class RatingController

            object CameraController

            class Controllable

            class ControllerState
        """.trimIndent()

        assertEquals(
            listOf(
                "Name 'RatingController' after its role instead of the 'Controller' suffix.",
                "Name 'CameraController' after its role instead of the 'Controller' suffix."
            ),
            rule.lintWithContext(environment, code).map { finding -> finding.message }
        )
    }

    @Test
    fun GIVEN_typealias_with_forbidden_names_in_domain_model_WHEN_linted_THEN_reports_each_like_a_type() {
        val code = """
            package ru.astrainteractive.aspekt.module.jail.model

            typealias JailManager = String

            typealias JailController = String

            typealias JailModel = String

            typealias JailEntity = String

            typealias JailService = String

            typealias JailName = String
        """.trimIndent()

        assertEquals(
            listOf(
                "Name 'JailManager' after its role instead of the 'Manager' suffix.",
                "Name 'JailController' after its role instead of the 'Controller' suffix.",
                "Remove the 'Model' suffix from the domain type 'JailModel'.",
                "Remove the 'Entity' suffix from the domain type 'JailEntity'.",
                "Remove the word Service from 'JailService': a pure rule is a util function and a capability a " +
                    "technology provides is a contract named for its role; only a component the platform runs on " +
                    "its own lifecycle is named Service, and it lives in a service package " +
                    "(arch-domain.md, Domain service)."
            ),
            rule.lintWithContext(environment, code).map { finding -> finding.message }
        )
    }

    @Test
    fun GIVEN_typealias_names_allowed_by_their_package_WHEN_linted_THEN_reports_nothing() {
        val service = """
            package ru.astrainteractive.aspekt.module.jail.service

            typealias UnJailService = String
        """.trimIndent()
        val viewModel = """
            package ru.astrainteractive.aspekt.module.jail.viewmodel

            typealias JailModel = String
        """.trimIndent()
        val technology = """
            package ru.astrainteractive.aspekt.module.jail.data.exposed.model

            typealias JailEntity = String
        """.trimIndent()
        val contract = """
            package ru.astrainteractive.astrarating.data.dao.rating.api

            typealias RatingApi = String
        """.trimIndent()

        assertEquals(
            0,
            listOf(
                service,
                viewModel,
                technology,
                contract
            ).sumOf { code -> rule.lintWithContext(environment, code).size }
        )
    }

    @Test
    fun GIVEN_entity_suffix_below_a_project_technology_word_WHEN_linted_THEN_reports_only_without_the_word() {
        val code = """
            package x.data.mongo.rating.model

            class RatingEntity
        """.trimIndent()
        val projectRule = KindNameInPackage(YamlConfig.load(StringReader("technologyWords: [ mongo ]")))

        assertEquals(1, KindNameInPackage(Config.empty).lintWithContext(environment, code).size)
        assertEquals(0, projectRule.lintWithContext(environment, code).size)
    }

    @Test
    fun GIVEN_vague_data_contract_names_in_api_WHEN_linted_THEN_reports_each() {
        val code = """
            package ru.astrainteractive.astrarating.data.dao.rating.api

            interface RatingApi

            interface RatingDao

            interface RatingStorage

            interface RatingKrate
        """.trimIndent()

        val messages = rule.lintWithContext(environment, code).map { finding -> finding.message }

        assertEquals(4, messages.size)
        assertEquals(
            "Name the data contract 'RatingApi' <Aggregate>Repository: 'Api' is not a name for it, and Krate " +
                "stays for an implementation that is a krate (domain-shape.md, Repository contract names).",
            messages.first()
        )
    }

    @Test
    fun GIVEN_repository_contract_or_vague_name_elsewhere_WHEN_linted_THEN_reports_nothing() {
        val repository = """
            package ru.astrainteractive.astrarating.data.dao.rating.api

            interface RatingRepository
        """.trimIndent()
        val implementation = """
            package ru.astrainteractive.astrarating.data.krate.rating

            class RatingKrate

            interface RatingStorage
        """.trimIndent()
        val nested = """
            package ru.astrainteractive.astrarating.data.dao.rating.api

            class RatingRepository {
                class RatingApi
            }
        """.trimIndent()

        assertEquals(
            0,
            listOf(
                repository,
                implementation,
                nested
            ).sumOf { code -> rule.lintWithContext(environment, code).size }
        )
    }

    @Test
    fun GIVEN_vague_contract_name_in_technology_unit_WHEN_linted_THEN_reports_nothing() {
        val context = UnitContext(
            UnitKind.TECHNOLOGY,
            ProductKind.APP,
            false,
            emptySet(),
            emptyList()
        )
        val config = YamlConfig.load(StringReader("unitContext: '${context.encode()}'"))
        val code = "package ru.astrainteractive.astrarating.data.krate.rating.api\ninterface RatingKrate"

        assertEquals(0, KindNameInPackage(config).lintWithContext(environment, code).size)
        assertEquals(1, rule.lintWithContext(environment, code).size)
    }
}
