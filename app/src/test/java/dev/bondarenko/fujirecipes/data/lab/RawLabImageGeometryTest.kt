package dev.bondarenko.fujirecipes.data.lab

import android.media.ExifInterface
import kotlin.test.Test
import kotlin.test.assertEquals

class RawLabImageGeometryTest {
    private val portrait = RawLabImageGeometry(6000, 4000, ExifInterface.ORIENTATION_ROTATE_90)
    private val thumbnail = RawLabImageGeometry(960, 640, ExifInterface.ORIENTATION_UNDEFINED)

    @Test
    fun `uses the displayed aspect to size the preview frame`() {
        assertEquals(2f / 3f, portrait.displayAspect)
        assertEquals(1.5f, thumbnail.displayAspect)
    }

    @Test
    fun `restores the source orientation on a sideways camera JPEG`() {
        assertEquals(ExifInterface.ORIENTATION_ROTATE_90, portrait.orientationFor(thumbnail))
        val opposite = portrait.copy(orientation = ExifInterface.ORIENTATION_ROTATE_270)
        assertEquals(ExifInterface.ORIENTATION_ROTATE_270, opposite.orientationFor(thumbnail))
    }

    @Test
    fun `keeps an already upright JPEG and removes a second rotation`() {
        val upright = RawLabImageGeometry(640, 960, ExifInterface.ORIENTATION_NORMAL)
        assertEquals(ExifInterface.ORIENTATION_NORMAL, portrait.orientationFor(upright))
        val doubleRotation = upright.copy(orientation = ExifInterface.ORIENTATION_ROTATE_90)
        assertEquals(ExifInterface.ORIENTATION_NORMAL, portrait.orientationFor(doubleRotation))
    }

    @Test
    fun `keeps a valid orientation supplied by the camera`() {
        val alreadyTagged = thumbnail.copy(orientation = ExifInterface.ORIENTATION_ROTATE_90)
        assertEquals(alreadyTagged.orientation, portrait.orientationFor(alreadyTagged))
        val landscape = portrait.copy(orientation = ExifInterface.ORIENTATION_NORMAL)
        assertEquals(thumbnail.orientation, landscape.orientationFor(thumbnail))
    }
}
