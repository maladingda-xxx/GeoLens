package com.example.geolens.data.media

import androidx.exifinterface.media.ExifInterface
import org.junit.Assert.assertArrayEquals
import org.junit.Test

class DraftImageStoreTest {
    @Test
    fun `all EXIF orientations map the corners of a scaled non square image`() {
        val expected = mapOf(
            ExifInterface.ORIENTATION_NORMAL to floatArrayOf(0f, 0f, 40f, 0f, 40f, 20f, 0f, 20f),
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL to floatArrayOf(40f, 0f, 0f, 0f, 0f, 20f, 40f, 20f),
            ExifInterface.ORIENTATION_ROTATE_180 to floatArrayOf(40f, 20f, 0f, 20f, 0f, 0f, 40f, 0f),
            ExifInterface.ORIENTATION_FLIP_VERTICAL to floatArrayOf(0f, 20f, 40f, 20f, 40f, 0f, 0f, 0f),
            ExifInterface.ORIENTATION_TRANSPOSE to floatArrayOf(0f, 0f, 0f, 40f, 20f, 40f, 20f, 0f),
            ExifInterface.ORIENTATION_ROTATE_90 to floatArrayOf(20f, 0f, 20f, 40f, 0f, 40f, 0f, 0f),
            ExifInterface.ORIENTATION_TRANSVERSE to floatArrayOf(20f, 40f, 20f, 0f, 0f, 0f, 0f, 40f),
            ExifInterface.ORIENTATION_ROTATE_270 to floatArrayOf(0f, 40f, 0f, 0f, 20f, 0f, 20f, 40f),
        )
        val corners = listOf(0f to 0f, 80f to 0f, 80f to 40f, 0f to 40f)
        for ((orientation, result) in expected) {
            val m = exifTransform(orientation, 80, 40, 40, 20)
            val mapped = corners.flatMap { (x, y) ->
                listOf(m[0] * x + m[1] * y + m[2], m[3] * x + m[4] * y + m[5])
            }.toFloatArray()
            assertArrayEquals("EXIF orientation $orientation", result, mapped, 0.001f)
        }
    }
}
