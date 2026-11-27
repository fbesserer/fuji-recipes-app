package dev.bondarenko.fujirecipes.camera.raw

import dev.bondarenko.fujirecipes.camera.CameraModels
import dev.bondarenko.fujirecipes.data.fields.EnumFieldDef
import dev.bondarenko.fujirecipes.data.fields.EnumOption
import dev.bondarenko.fujirecipes.data.fields.NumberField
import dev.bondarenko.fujirecipes.data.fields.RecipeField
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Which recipe fields a connected body's RAW engine will actually act on.
 *
 * The lab exists to let someone change a setting and watch the picture change, so a control
 * that silently does nothing is worse than one that is absent. This answers that question for
 * the parameter panel, and it answers it from [NATIVE_625_FIELD_IDS] — the same table
 * `patchRawDevelopmentProfile` writes from — rather than from a second list that would drift
 * away from it on the first added field.
 *
 * A model here is one with a **verified** adapter. The profile still validates its own shape
 * at render time, so an X-T50 that returns an unexpected `0xD185` blob is refused even though
 * this reports its field set: this is what the adapter can do, not a promise about the blob.
 */
fun rawSupportedFieldIds(cameraModel: String?): Set<String> =
    when (cameraModel?.let(CameraModels::normaliseModel)) {
        "XT5" -> XT5_FIELD_IDS
        "X100VI", "XT50" -> NATIVE_625_FIELD_IDS
        else -> emptySet()
    }

/** Limits the Lab's choices to values encoded by the partial X-T5 adapter. */
fun rawLabFields(
    cameraModel: String?,
    fields: List<RecipeField>,
    settings: JsonObject,
    captureDynamicRange: Int? = null,
): List<RecipeField> {
    if (cameraModel?.let(CameraModels::normaliseModel) != "XT5") return fields

    val grainEffect = (settings["grainEffect"] as? JsonPrimitive)?.content ?: "off"
    val grainSize = (settings["grainSize"] as? JsonPrimitive)?.content ?: "small"
    val whiteBalance = (settings["whiteBalance"] as? JsonPrimitive)?.content
    val enumOptions = mapOf(
        "dynamicRange" to (xt5RawDynamicRangeCodes(captureDynamicRange).keys + "dr-auto"),
        "filmSimulation" to XT5_FILM_SIMULATION_CODES.keys,
        "whiteBalance" to XT5_WHITE_BALANCE_CODES.keys,
        "grainEffect" to XT5_GRAIN_CODES.keys.filter { it.second == grainSize }.map { it.first }.toSet(),
        "grainSize" to XT5_GRAIN_CODES.keys.filter { it.first == grainEffect }.map { it.second }.toSet(),
        "colorChromeEffect" to XT5_EFFECT_CODES.keys,
        "colorChromeFxBlue" to XT5_EFFECT_CODES.keys,
    )
    return fields.mapNotNull { field ->
        when (field) {
            is EnumFieldDef -> enumOptions[field.id]?.let { allowed ->
                field.copy(options = field.options.filter { it.id in allowed })
            } ?: field
            is NumberField -> when (field.id) {
                "highIsoNR" -> EnumFieldDef(
                    id = field.id,
                    group = field.group,
                    label = field.label,
                    options = XT5_NOISE_REDUCTION_CODES.keys.map { EnumOption(it.toString(), it.toString()) },
                    defaultValue = field.defaultValue.toString(),
                )
                "wbShiftRed", "wbShiftBlue" -> field.takeIf { whiteBalance in XT5_WHITE_BALANCE_CODES }
                "exposureCompensation" -> field.copy(step = 1.0 / 3)
                else -> field
            }
        }
    }
}

/** Whether this build carries a RAW recipe mapping for the model at all. */
fun isRawDevelopmentCalibrated(cameraModel: String?): Boolean =
    rawSupportedFieldIds(cameraModel).isNotEmpty()

/**
 * The field set to edit against when no camera is attached.
 *
 * Editing is allowed with nothing plugged in — only rendering needs a body — and the panel
 * still has to decide which band each control sits in. The verified native set is the honest
 * guess: it is what every calibrated body in this build supports.
 */
val DEFAULT_RAW_SUPPORTED_FIELD_IDS: Set<String> = NATIVE_625_FIELD_IDS
