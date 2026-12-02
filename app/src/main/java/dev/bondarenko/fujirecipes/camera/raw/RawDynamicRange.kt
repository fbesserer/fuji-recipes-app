package dev.bondarenko.fujirecipes.camera.raw

import dev.bondarenko.fujirecipes.camera.CameraModels
import dev.bondarenko.fujirecipes.data.photo.PhotoReadResult
import dev.bondarenko.fujirecipes.data.photo.parseRecipeFromJpeg
import dev.bondarenko.fujirecipes.data.raweditor.readRafPreview
import java.io.File
import java.io.IOException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Uses the original JPEG inside the RAF, where Fuji records the actual capture DR. */
internal fun readXt5CaptureDynamicRange(raf: File): Int? {
    val preview = try {
        readRafPreview(raf)
    } catch (_: IOException) {
        return null
    } catch (_: IllegalArgumentException) {
        return null
    }
    val photo = (parseRecipeFromJpeg(preview) as? PhotoReadResult.Success)?.recipe ?: return null
    return photo.developmentDynamicRange.takeIf { photo.cameraModel?.let(CameraModels::normaliseModel) == "XT5" }
}

internal fun xt5RawDynamicRangeCodes(captureDynamicRange: Int?): Map<String, Int> =
    RAW_DYNAMIC_RANGE_CODES.filterValues { it <= (captureDynamicRange ?: 100) }

/** Clamps explicit DR requests for development. Auto lets the adapter preserve the native word. */
internal fun limitRawDynamicRange(
    cameraModel: String?,
    captureDynamicRange: Int?,
    settings: JsonObject,
): JsonObject {
    if (cameraModel?.let(CameraModels::normaliseModel) != "XT5") return settings
    val requested = (settings["dynamicRange"] as? JsonPrimitive)?.content ?: return settings
    val requestedCode = RAW_DYNAMIC_RANGE_CODES[requested] ?: return settings
    val (id, code) = xt5RawDynamicRangeCodes(captureDynamicRange).maxBy { it.value }
    return if (requestedCode > code) {
        JsonObject(settings + ("dynamicRange" to JsonPrimitive(id)))
    } else {
        settings
    }
}
