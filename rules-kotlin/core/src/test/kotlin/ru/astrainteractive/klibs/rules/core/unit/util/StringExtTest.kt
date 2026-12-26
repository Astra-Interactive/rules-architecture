@file:Suppress("FunctionNaming")

package ru.astrainteractive.klibs.rules.core.unit.util

import org.junit.jupiter.api.Test
import ru.astrainteractive.klibs.rules.core.unit.model.UnitContext
import ru.astrainteractive.klibs.rules.core.unit.model.UnitKind
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.Base64
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class StringExtTest {
    private fun policyWire(disabledCount: Int, vararg fields: String): String {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { output ->
            output.writeInt(UnitContext.TRANSPORT_VERSION)
            output.writeUTF("ui")
            output.writeBoolean(false)
            output.writeBoolean(false)
            output.writeBoolean(false)
            output.writeInt(0)
            output.writeInt(0)
            output.writeInt(disabledCount)
            fields.toList().chunked(2).forEach { entry ->
                output.writeUTF(entry[0])
                output.writeUTF(entry[1])
            }
            output.writeInt(0)
        }
        return Base64.getEncoder().encodeToString(bytes.toByteArray())
    }

    private fun replaceWireText(encoded: String, old: String, replacement: String): String {
        val bytes = Base64.getDecoder().decode(encoded)
        val oldBytes = old.encodeToByteArray()
        val start = bytes.indices.first { offset ->
            bytes.drop(offset).take(oldBytes.size) == oldBytes.toList()
        }
        replacement.encodeToByteArray().copyInto(bytes, start)
        return Base64.getEncoder().encodeToString(bytes)
    }

    @Test
    fun GIVEN_command_line_names_WHEN_parsed_THEN_maps_known_names_and_rejects_unknown_ones() {
        val names = listOf(
            "entry-point",
            "api",
            "impl",
            "technology",
            "ui",
            "core",
            "fake"
        )

        assertEquals(UnitKind.entries, names.map(String::toUnitKindOrNull))
        assertNull("library".toUnitKindOrNull())
        assertNull("context".toUnitKindOrNull())
    }

    @Test
    fun GIVEN_stale_transport_versions_WHEN_decoded_THEN_rejects_with_version_mismatch() {
        listOf(2, 3, 4, 6).forEach { version ->
            val bytes = ByteArrayOutputStream()
            DataOutputStream(bytes).use { output ->
                output.writeInt(version)
                output.writeUTF("api")
            }
            val encoded = Base64.getEncoder().encodeToString(bytes.toByteArray())
            val error = assertFailsWith<IllegalArgumentException> { encoded.toUnitContext() }
            assertTrue(error.message.orEmpty().contains("transport version $version"))
            assertTrue(error.message.orEmpty().contains("expected ${UnitContext.TRANSPORT_VERSION}"))
        }
    }

    @Test
    fun GIVEN_corrupt_or_incompatible_context_WHEN_decoded_THEN_fails_instead_of_guessing() {
        val encoded = UnitContext(
            UnitKind.TECHNOLOGY,
            false,
            emptySet(),
            emptyList()
        ).encode()

        assertFailsWith<IllegalArgumentException> { "not base64!".toUnitContext() }
        val truncated = ByteArrayOutputStream().also { stream ->
            DataOutputStream(stream).use { output -> output.writeInt(UnitContext.TRANSPORT_VERSION) }
        }
        assertFailsWith<IllegalArgumentException> {
            Base64.getEncoder().encodeToString(truncated.toByteArray()).toUnitContext()
        }
        assertFailsWith<IllegalArgumentException> {
            replaceWireText(
                encoded,
                "technology",
                "invalidxxx"
            ).toUnitContext()
        }
        val trailing = Base64.getDecoder().decode(encoded) + byteArrayOf(0)
        assertFailsWith<IllegalArgumentException> {
            Base64.getEncoder().encodeToString(trailing).toUnitContext()
        }
    }

    @Test
    fun GIVEN_invalid_compose_capability_WHEN_decoded_THEN_rejects_corrupt_context() {
        val context = UnitContext(
            UnitKind.IMPL,
            false,
            emptySet(),
            listOf(
                UnitContext.Compilation(
                    "jvm:main",
                    emptyMap(),
                    false,
                    false,
                    emptySet()
                )
            )
        )

        assertFailsWith<IllegalStateException> {
            replaceWireText(
                context.encode(),
                "false",
                "bogus"
            ).toUnitContext()
        }
    }

    @Test
    fun GIVEN_corrupt_reason_entries_WHEN_decoded_THEN_rejects_each_malformed_policy() {
        val malformed = listOf(
            policyWire(-1),
            policyWire(
                1,
                " ",
                "reason"
            ),
            policyWire(
                1,
                "UnitDependency",
                " "
            ),
            policyWire(
                2,
                "UnitDependency",
                "first",
                "UnitDependency",
                "second"
            )
        )

        malformed.forEach { encoded ->
            assertFailsWith<IllegalArgumentException> { encoded.toUnitContext() }
        }
    }
}
