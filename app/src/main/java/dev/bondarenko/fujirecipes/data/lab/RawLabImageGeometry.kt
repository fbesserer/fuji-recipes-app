package dev.bondarenko.fujirecipes.data.lab

import android.media.ExifInterface
import dev.bondarenko.fujirecipes.camera.usb.RawDevelopmentResult
import dev.bondarenko.fujirecipes.camera.usb.readJpegDimensions
import java.io.File
import java.io.IOException

data class RawLabImageGeometry(val width: Int, val height: Int, val orientation: Int) {
    val displayAspect: Float
        get() = if (orientation.swapsAxes) height.toFloat() / width else width.toFloat() / height

    internal fun orientationFor(result: RawLabImageGeometry): Int {
        val sourceIsPortrait = displayAspect < 1f
        // Keep a camera-supplied transform that already gives the expected alignment.
        if (result.orientation in 2..8 && (result.displayAspect < 1f) == sourceIsPortrait) {
            return result.orientation
        }
        // Some cameras return physically rotated pixels. Do not transpose them a second time.
        if ((orientation.swapsAxes || result.orientation.swapsAxes) &&
            (result.width < result.height) == sourceIsPortrait
        ) {
            return if (result.orientation.swapsAxes) ExifInterface.ORIENTATION_NORMAL else result.orientation
        }
        return orientation.takeIf { it in 2..8 } ?: result.orientation
    }
}

// EXIF orientations 5 through 8 transpose the stored dimensions.
private val Int.swapsAxes: Boolean get() = this in 5..8

internal fun File.readRawLabImageGeometry(): RawLabImageGeometry? {
    val (width, height) = readJpegDimensions() ?: return null
    if (width <= 0 || height <= 0) return null
    val orientation = try {
        ExifInterface(absolutePath).orientation()
    } catch (_: IOException) {
        ExifInterface.ORIENTATION_UNDEFINED
    }
    return RawLabImageGeometry(width, height, orientation)
}

internal fun RawDevelopmentResult.preserveRawLabOrientation(
    source: RawLabImageGeometry?,
): RawDevelopmentResult {
    if (source == null) return this
    val width = width?.takeIf { it > 0 } ?: return this
    val height = height?.takeIf { it > 0 } ?: return this
    val exif = ExifInterface(jpeg.absolutePath)
    val existing = exif.orientation()
    val orientation = source.orientationFor(RawLabImageGeometry(width, height, existing))
    if (orientation != existing) {
        exif.setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
        exif.saveAttributes()
    }
    return if (orientation.swapsAxes) copy(width = height, height = width) else this
}

private fun ExifInterface.orientation(): Int =
    getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_UNDEFINED)
