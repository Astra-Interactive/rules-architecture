@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.declaration.detekt

import dev.detekt.api.Config
import dev.detekt.api.Finding
import dev.detekt.core.config.YamlConfig
import dev.detekt.test.lint
import org.junit.jupiter.api.Test
import java.io.StringReader
import kotlin.test.assertEquals

internal class ModelInitShapeTest {
    private val rule = ModelInitShape(Config.empty)

    @Test
    fun GIVEN_init_with_other_statements_in_model_WHEN_linted_THEN_reports_each() {
        val code = """
            package com.example.jail.model

            data class JailInmate(val name: String, val days: Int) {
                init {
                    require(days > 0) { "days must be positive" }
                    val normalized = name.trim()
                    audit(normalized)
                    println(name)
                }
            }

            object Limits {
                init {
                    register()
                }
            }
        """.trimIndent()

        val messages = rule.lint(code).map(Finding::message)

        assertEquals(4, messages.size)
        assertEquals(
            "Keep only require, requireNotNull, check and checkNotNull calls in the init block of a model type: " +
                "move 'val normalized = name.trim()' to a rule in util " +
                "(domain-shape.kt.md, Model shape).",
            messages.first()
        )
    }

    @Test
    fun GIVEN_init_of_only_invariant_checks_WHEN_linted_THEN_reports_nothing() {
        val code = """
            package com.example.jail.model

            data class JailInmate(val name: String?, val days: Int, val cell: Int) {
                init {
                    require(days > 0) { "days must be positive" }
                    requireNotNull(name)
                    check(cell >= 0)
                    checkNotNull(name)
                }

                class Draft(val note: String) {
                    init {
                        require(note.isNotBlank())
                    }
                }
            }

            class WithoutInit(val name: String)
        """.trimIndent()

        assertEquals(0, rule.lint(code).size)
    }

    @Test
    fun GIVEN_init_with_other_statements_outside_domain_model_WHEN_linted_THEN_reports_nothing() {
        val usecase = """
            package com.example.jail.usecase

            class JailUseCase(val name: String) {
                init {
                    println(name)
                }
            }
        """.trimIndent()
        val technologyModel = """
            package com.example.jail.data.exposed.model

            class JailRow(val name: String) {
                init {
                    println(name)
                }
            }
        """.trimIndent()

        assertEquals(0, rule.lint(usecase).size + rule.lint(technologyModel).size)
    }

    @Test
    fun GIVEN_project_technology_word_WHEN_model_below_it_has_init_THEN_reports_only_without_the_word() {
        val code = """
            package x.data.mongo.rating.model

            class RatingDocument(val value: Int) {
                init {
                    println(value)
                }
            }
        """.trimIndent()
        val projectRule = ModelInitShape(YamlConfig.load(StringReader("technologyWords: [ mongo ]")))

        assertEquals(1, ModelInitShape(Config.empty).lint(code).size)
        assertEquals(0, projectRule.lint(code).size)
    }
}
