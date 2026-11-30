package dev.bondarenko.fujirecipes.camera.raw

import java.util.Base64
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class XT5RawCalibrationTest {
    @Test
    fun `reproduces all captured Vision3 conversion profiles`() {
        val base = profileFixtures("read").single()
        val settings = mutableMapOf(
            "filmSimulation" to JsonPrimitive("nostalgic-negative"),
            "dynamicRange" to JsonPrimitive("dr100"),
            "grainEffect" to JsonPrimitive("strong"),
            "grainSize" to JsonPrimitive("small"),
            "colorChromeEffect" to JsonPrimitive("strong"),
            "colorChromeFxBlue" to JsonPrimitive("off"),
            "whiteBalance" to JsonPrimitive("fluorescent-1"),
            "wbShiftRed" to JsonPrimitive(-5),
            "wbShiftBlue" to JsonPrimitive(0),
            "highlightTone" to JsonPrimitive(4),
            "shadowTone" to JsonPrimitive(3),
            "color" to JsonPrimitive(-1),
            "sharpness" to JsonPrimitive(-2),
            "highIsoNR" to JsonPrimitive(-4),
            "clarity" to JsonPrimitive(-2),
            "exposureCompensation" to JsonPrimitive(0),
        )
        val captures = profileFixtures("writes")
        val changes = listOf(
            "filmSimulation" to JsonPrimitive("provia"),
            "grainSize" to JsonPrimitive("large"),
            "grainEffect" to JsonPrimitive("weak"),
            "colorChromeEffect" to JsonPrimitive("off"),
            "colorChromeFxBlue" to JsonPrimitive("strong"),
            "wbShiftRed" to JsonPrimitive(0),
            "wbShiftBlue" to JsonPrimitive(3),
            "whiteBalance" to JsonPrimitive("daylight"),
            "highlightTone" to JsonPrimitive(-1.5),
            "shadowTone" to JsonPrimitive(-1.5),
            "color" to JsonPrimitive(0),
            "sharpness" to JsonPrimitive(0),
            "highIsoNR" to JsonPrimitive(0),
            "clarity" to JsonPrimitive(0),
            "exposureCompensation" to JsonPrimitive(2.0 / 3),
        )
        assertEquals(changes.size + 1, captures.size)

        for ((index, expected) in captures.withIndex()) {
            if (index > 0) {
                val (id, value) = changes[index - 1]
                settings[id] = value
            }
            val patch = patchRawDevelopmentProfile("X-T5", base, JsonObject(settings))
            assertContentEquals(expected, patch.bytes, "Captured profile #${index + 1}")
            assertEquals(rawSupportedFieldIds("X-T5"), patch.appliedFields.toSet())
        }
        assertContentEquals(profileFixtures("read").single(), base)
    }

    @Test
    fun `preserves unsupported enum values and invalid numeric settings`() {
        val base = profileFixtures("read").single()
        val settings = JsonObject(
            mapOf(
                "filmSimulation" to JsonPrimitive("classic-negative"),
                "whiteBalance" to JsonPrimitive("color-temp"),
                "wbShiftRed" to JsonPrimitive(7),
                "grainEffect" to JsonPrimitive("weak"),
                "grainSize" to JsonPrimitive("small"),
                "colorChromeEffect" to JsonPrimitive("weak"),
                "highIsoNR" to JsonPrimitive(-2),
                "exposureCompensation" to JsonPrimitive(50),
                "highlightTone" to JsonPrimitive(-10),
            ),
        )
        val patch = patchRawDevelopmentProfile("X-T5", base, settings)

        assertContentEquals(base.copyOf(629).apply { this[2] = 9 }, patch.bytes)
        assertTrue(settings.keys.all { it in patch.preservedFields })
    }

    @Test
    fun `reproduces DR100 and DR200 writes for the same RAF`() {
        val base = profileFixtures("dr-read").single()
        val captures = profileFixtures("dr")
        val recipe = JsonObject(
            mapOf(
                "filmSimulation" to JsonPrimitive("nostalgic-negative"),
                "grainEffect" to JsonPrimitive("strong"),
                "grainSize" to JsonPrimitive("small"),
                "colorChromeEffect" to JsonPrimitive("strong"),
                "whiteBalance" to JsonPrimitive("fluorescent-1"),
                "wbShiftRed" to JsonPrimitive(-5),
                "highlightTone" to JsonPrimitive(4),
                "shadowTone" to JsonPrimitive(3),
                "color" to JsonPrimitive(-1),
                "sharpness" to JsonPrimitive(-2),
                "highIsoNR" to JsonPrimitive(-4),
                "clarity" to JsonPrimitive(-2),
            ),
        )
        val choices = listOf("dr100", "dr200", "dr100")
        assertEquals(choices.size, captures.size)
        for ((index, choice) in choices.withIndex()) {
            val settings = JsonObject(recipe + ("dynamicRange" to JsonPrimitive(choice)))
            val patch = patchRawDevelopmentProfile("X-T5", base, settings)
            assertContentEquals(captures[index], patch.bytes, "DR capture #${index + 1}")
            assertTrue("dynamicRange" in patch.appliedFields)
        }

        val auto = patchRawDevelopmentProfile("X-T5", base, recipe)
        assertContentEquals(captures.first(), auto.bytes)
        assertTrue("dynamicRange" in auto.preservedFields)
    }

    @Test
    fun `reproduces all four DR writes captured from a DR400 RAF`() {
        // The camera read after the DR400 conversion preserves its native DR400 setting.
        val base = capturedProfiles("x-t5-d185-dr400-read").single()
        val captures = capturedProfiles("x-t5-d185-dr400-writes")
        val choices = listOf("dr100", "dr200", "dr400", "dr100")

        assertEquals(choices.size, captures.size)
        for ((choice, expected) in choices.zip(captures)) {
            val settings = JsonObject(mapOf("dynamicRange" to JsonPrimitive(choice)))
            val patch = patchRawDevelopmentProfile("X-T5", base, settings)
            assertContentEquals(expected, patch.bytes, choice)
            assertTrue("dynamicRange" in patch.appliedFields)
        }

        val auto = patchRawDevelopmentProfile(
            "X-T5", base, JsonObject(mapOf("dynamicRange" to JsonPrimitive("dr-auto"))),
        )
        assertContentEquals(captures[2], auto.bytes)
        assertTrue("dynamicRange" in auto.preservedFields)
    }

    @Test
    fun `reproduces the film simulation writes from the rest calibration capture`() {
        val base = capturedProfiles("x-t5-d185-film-read").single()
        val captures = capturedProfiles("x-t5-d185-film-writes")
        val choices = listOf("provia", "provia", "astia", "classic-chrome", "reala-ace", "acros")

        assertEquals(choices.size, captures.size)
        for ((choice, expected) in choices.zip(captures)) {
            val settings = JsonObject(mapOf("filmSimulation" to JsonPrimitive(choice)))
            val patch = patchRawDevelopmentProfile("X-T5", base, settings)
            assertContentEquals(expected, patch.bytes, choice)
            assertTrue("filmSimulation" in patch.appliedFields)
        }
    }

    private fun profileFixtures(kind: String): List<ByteArray> =
        capturedProfiles("x-t5-vision3-d185-$kind")

    private fun capturedProfiles(name: String): List<ByteArray> =
        checkNotNull(javaClass.getResource("/camera/raw/$name.b64"))
            .readText()
            .lineSequence()
            .filter { it.isNotBlank() }
            .map { Base64.getDecoder().decode(it) }
            .toList()
}
