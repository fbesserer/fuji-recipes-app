package dev.bondarenko.fujirecipes.data.lab

import dev.bondarenko.fujirecipes.camera.raw.DEFAULT_RAW_SUPPORTED_FIELD_IDS
import dev.bondarenko.fujirecipes.camera.raw.RAW_UNRENDERED_FIELD_IDS
import dev.bondarenko.fujirecipes.camera.raw.RawProfilePatch
import dev.bondarenko.fujirecipes.camera.usb.RawDevelopmentResult
import dev.bondarenko.fujirecipes.camera.usb.RawRenderQuality
import dev.bondarenko.fujirecipes.data.model.Recipe
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RawLabStateTest {

    @Test
    fun `a recipe becomes both the working copy and the baseline`() {
        val recipe = recipe(buildJsonObject { put("filmSimulation", "velvia") })

        val state = RawLabState().applying(recipe)

        assertEquals(recipe.settings, state.settings)
        assertFalse(state.isDirty, "applying a recipe is not an edit")
        assertEquals("Velvia days", state.appliedRecipeName)
    }

    @Test
    fun `editing after applying a recipe is dirty`() {
        val state = RawLabState()
            .applying(recipe(buildJsonObject { put("filmSimulation", "velvia") }))
            .withSetting("clarity", JsonPrimitive(3))

        assertTrue(state.isDirty)
    }

    @Test
    fun `an opened RAF with nothing done to it has nothing to lose`() {
        assertFalse(loaded().hasUnsavedChanges)
        assertFalse(RawLabState().withSetting("clarity", JsonPrimitive(3)).hasUnsavedChanges)
    }

    @Test
    fun `a render is stale as soon as the settings move`() {
        val rendered = buildJsonObject { put("filmSimulation", "provia") }
        val state = loaded().copy(settings = rendered)
            .renderStarted()
            .renderSucceeded(result(), rendered)

        assertFalse(state.isPreviewStale)
        assertTrue(state.withSetting("clarity", JsonPrimitive(2)).isPreviewStale)
    }

    @Test
    fun `automatic rendering waits for a change, a file and an idle camera`() {
        assertTrue(loaded().shouldAutoRender(), "a freshly opened RAF renders its first picture")

        val started = loaded().renderStarted()
        val idle = started.renderSucceeded(result(), started.settings)

        assertFalse(idle.shouldAutoRender(), "nothing has changed since the last render")

        val edited = idle.withSetting("clarity", JsonPrimitive(1))
        assertTrue(edited.shouldAutoRender())
        assertFalse(edited.renderStarted().shouldAutoRender(), "a render is already running")
        assertFalse(
            edited.copy(autoPreview = false).shouldAutoRender(),
            "the automatic mode is off",
        )
        assertFalse(
            RawLabState().withAutoPreview(true).shouldAutoRender(),
            "there is no RAF to render",
        )
    }

    @Test
    fun `two failures in a row switch automatic rendering off`() {
        val state = loaded().withAutoPreview(true)

        val once = state.renderFailed("Camera busy")
        assertTrue(once.autoPreview, "one refusal is not a pattern")

        val twice = once.renderStarted().renderFailed("Camera busy")
        assertFalse(twice.autoPreview)
    }

    @Test
    fun `a failed render keeps the last picture`() {
        val started = loaded().renderStarted()
        val state = started
            .renderSucceeded(result(), started.settings)
            .renderStarted()
            .renderFailed("The camera stopped responding")

        assertTrue(state.preview != null)
        assertEquals("The camera stopped responding", state.error)
        assertFalse(state.isRendering)
    }

    @Test
    fun `each render gets its own output number`() {
        // Two renders writing to one path would leave an image loader showing the first.
        val first = loaded().renderStarted()
        val second = first.renderSucceeded(result(), first.settings).renderStarted()

        assertTrue(second.serial > first.serial)
    }

    @Test
    fun `only the fields the camera renders are offered`() {
        val fields = RawLabState().fromDefaults().renderedFields(DEFAULT_RAW_SUPPORTED_FIELD_IDS)

        assertTrue(fields.any { it.id == "filmSimulation" })
        // Advisory in the recipe form, but the RAW profile carries it at native index 4.
        assertTrue(fields.any { it.id == "exposureCompensation" })
        // Nothing the camera will not act on: no ISO advice, no D-range priority.
        assertTrue(fields.none { it.id in RAW_UNRENDERED_FIELD_IDS })
    }

    @Test
    fun `switching RAFs keeps shared settings and only shows that RAF's preview`() {
        val first = RawLabSource(File("first.raf"), "first.raf", 200, null)
        val second = RawLabSource(File("second.raf"), "second.raf", 100, null)
        val batch = RawLabState().withSources(listOf(first, second))
        val developed = batch.renderStarted().renderSucceeded(result(), batch.settings)

        val switched = developed.selectSource(1)
        assertEquals(second.file, switched.raf)
        assertEquals(100, switched.captureDynamicRange)
        assertEquals(developed.settings, switched.settings)
        assertEquals(null, switched.preview)
        assertTrue(switched.shouldAutoRender())

        val returned = switched.selectSource(0)
        assertEquals(developed.preview, returned.preview)
        assertFalse(returned.shouldAutoRender())
    }

    @Test
    fun `only a full-resolution render is the finished file`() {
        // Saving is what asks for a full render, so a preview-sized frame must never present
        // itself as the JPEG worth keeping.
        val started = loaded().renderStarted()

        // A real file on disk: the property asks whether there is something to write, not
        // only what the camera called it.
        val jpeg = createTempDirectory("raw-lab-save").toFile().resolve("render.jpg")
        jpeg.writeBytes(byteArrayOf(1, 2, 3))

        val full = started.renderSucceeded(result(jpeg), started.settings)
        assertTrue(full.hasFullResolutionPreview)
        assertFalse(full.withSetting("clarity", JsonPrimitive(2)).hasFullResolutionPreview)

        val thumbnail = started.renderSucceeded(
            result(jpeg).copy(quality = RawRenderQuality.PREVIEW, fromThumbnail = true),
            started.settings,
        )
        assertFalse(thumbnail.hasFullResolutionPreview)

        // And a file the cache has since cleared is not one to offer either.
        jpeg.delete()
        assertFalse(full.hasFullResolutionPreview)
    }

    @Test
    fun `settings the lab never draws still survive an edit`() {
        // Not shown is not dropped: a field the panel omits has to come back out of a save.
        val state = RawLabState()
            .applying(recipe(buildJsonObject { put("isoMax", 6400) }))
            .withSetting("clarity", JsonPrimitive(2))

        assertEquals(JsonPrimitive(6400), state.settings["isoMax"])
    }

    @Test
    fun `a monochrome simulation removes the colour control entirely`() {
        val state = RawLabState().fromDefaults()
            .withSetting("filmSimulation", JsonPrimitive("acros"))

        assertFalse(
            state.renderedFields(DEFAULT_RAW_SUPPORTED_FIELD_IDS).any { it.id == "color" },
        )
    }

    @Test
    fun `an edit is unsaved until a JPEG of it is saved, and again after the next edit`() {
        val edited = loaded().withSetting("clarity", JsonPrimitive(3))
        assertTrue(edited.hasUnsavedChanges)

        val saved = edited.jpegSaved(edited.settings)
        assertFalse(saved.hasUnsavedChanges)

        assertTrue(saved.withSetting("clarity", JsonPrimitive(4)).hasUnsavedChanges)
    }

    @Test
    fun `a new RAF drops the picture but keeps the settings`() {
        val rendered = buildJsonObject { put("filmSimulation", "velvia") }
        val state = loaded().copy(settings = rendered)
            .renderStarted()
            .renderSucceeded(result(), rendered)
            .withRaf(File("/tmp/another.raf"), "another.raf")

        assertTrue(state.preview == null)
        assertEquals(rendered, state.settings)
        assertEquals("another.raf", state.rafName)
    }

    private fun loaded(): RawLabState =
        RawLabState().withRaf(File("/tmp/source.raf"), "source.raf")

    private fun result(jpeg: File = File("/tmp/render.jpg")): RawDevelopmentResult = RawDevelopmentResult(
        jpeg = jpeg,
        patch = RawProfilePatch(ByteArray(0), emptyList(), emptyList()),
        outputHandle = 1,
        width = 6_000,
        height = 4_000,
        quality = RawRenderQuality.FULL,
    )

    private fun recipe(settings: JsonObject, name: String = "Velvia days"): Recipe =
        Recipe(id = "r1", name = name, settings = settings)
}
